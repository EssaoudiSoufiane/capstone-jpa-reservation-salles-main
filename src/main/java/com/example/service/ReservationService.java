package com.example.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.persistence.EntityManager;
import javax.persistence.EntityTransaction;
import javax.persistence.OptimisticLockException;
import javax.persistence.TypedQuery;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Predicate;
import javax.persistence.criteria.Root;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;

/**
 * Regles de gestion de la reservation de salles.
 *
 * <p>La classe regroupe trois preoccupations complementaires :</p>
 * <ol>
 *   <li><strong>CRUD transactionnel</strong> — chaque operation publique ouvre (ou
 *       rejoint) une transaction et la termine explicitement ;</li>
 *   <li><strong>Regles metier</strong> — capacite d'accueil et non-chevauchement des
 *       creneaux d'une meme salle, signalees par des exceptions metier ;</li>
 *   <li><strong>Requetes</strong> — une version JPQL et une version Criteria API de la
 *       meme recherche, afin de comparer les deux approches.</li>
 * </ol>
 *
 * <p>Toutes les valeurs venant de l'exterieur passent par des parametres nommes
 * ({@code setParameter}), jamais par concatenation : c'est la protection de base contre
 * l'injection SQL.</p>
 */
public class ReservationService {

    private static final Logger LOGGER = Logger.getLogger(ReservationService.class.getName());

    /** Message impose par l'enonce pour signaler un conflit de version optimiste. */
    public static final String MESSAGE_CONFLIT_OPTIMISTE =
            "Conflit détecté, veuillez réessayer.";

    private final EntityManager em;

    public ReservationService(EntityManager em) {
        this.em = em;
    }

    // ------------------------------------------------------------------
    // Referentiel
    // ------------------------------------------------------------------

    public Utilisateur creerUtilisateur(String nom, String email, String telephone) {
        return dansTransaction("Creation utilisateur " + email, () -> {
            Utilisateur utilisateur = new Utilisateur(nom, email, telephone);
            em.persist(utilisateur);
            return utilisateur;
        });
    }

    public Salle creerSalle(String nom, int capacite, String batiment, String description) {
        return dansTransaction("Creation salle " + nom, () -> {
            Salle salle = new Salle(nom, capacite, batiment);
            salle.setDescription(description);
            em.persist(salle);
            return salle;
        });
    }

    public Equipement creerEquipement(String nom, String categorie) {
        return dansTransaction("Creation equipement " + nom, () -> {
            Equipement equipement = new Equipement(nom, categorie);
            em.persist(equipement);
            return equipement;
        });
    }

    public Salle equiper(Long salleId, Long equipementId) {
        return dansTransaction("Equipement de la salle " + salleId, () -> {
            Salle salle = salleObligatoire(salleId);
            Equipement equipement = equipementObligatoire(equipementId);
            salle.ajouterEquipement(equipement);
            return salle;
        });
    }

    // ------------------------------------------------------------------
    // Cycle de vie d'une reservation
    // ------------------------------------------------------------------

    /**
     * Cree une reservation apres avoir verifie la capacite et l'absence de chevauchement.
     *
     * @throws CapaciteDepasseeException  si la salle ou l'utilisateur n'existe pas, ou si
     *                                    le nombre de personnes depasse la capacite
     * @throws ConflitReservationException si le creneau chevauche une reservation active
     */
    public Reservation creerReservation(Long salleId, Long utilisateurId,
                                        LocalDateTime dateDebut, LocalDateTime dateFin,
                                        int nombrePersonnes, String motif) {
        return dansTransaction("Creation reservation salle " + salleId, () -> {
            Salle salle = salleObligatoire(salleId);
            Utilisateur utilisateur = utilisateurObligatoire(utilisateurId);
            validerCreneau(dateDebut, dateFin);
            validerCapacite(salle, nombrePersonnes);
            verifierDisponibilite(salle.getId(), dateDebut, dateFin, null);

            Reservation reservation = new Reservation(salle, utilisateur, dateDebut, dateFin,
                    nombrePersonnes);
            reservation.setMotif(motif);
            utilisateur.ajouterReservation(reservation);
            em.persist(reservation);
            return reservation;
        });
    }

    public Reservation confirmerReservation(Long reservationId) {
        return changerStatut(reservationId, StatutReservation.CONFIRMEE);
    }

    public Reservation annulerReservation(Long reservationId) {
        return changerStatut(reservationId, StatutReservation.ANNULEE);
    }

    public Reservation changerStatut(Long reservationId, StatutReservation statut) {
        return dansTransaction("Passage de la reservation " + reservationId + " a " + statut, () -> {
            Reservation reservation = reservationObligatoire(reservationId);
            reservation.setStatut(statut);
            return reservation;
        });
    }

    /**
     * Deplace une reservation sur un nouveau creneau. La reservation en cours de
     * modification est exclue du controle de chevauchement, sinon elle se detecterait
     * elle-meme.
     */
    public Reservation deplacerReservation(Long reservationId, LocalDateTime dateDebut,
                                           LocalDateTime dateFin, int nombrePersonnes) {
        return dansTransaction("Deplacement de la reservation " + reservationId, () -> {
            Reservation reservation = reservationObligatoire(reservationId);
            validerCreneau(dateDebut, dateFin);
            validerCapacite(reservation.getSalle(), nombrePersonnes);
            verifierDisponibilite(reservation.getSalle().getId(), dateDebut, dateFin, reservationId);

            reservation.setDateDebut(dateDebut);
            reservation.setDateFin(dateFin);
            reservation.setNombrePersonnes(nombrePersonnes);
            return reservation;
        });
    }

    public Reservation modifierMotif(Long reservationId, String motif) {
        return dansTransaction("Modification du motif de la reservation " + reservationId, () -> {
            Reservation reservation = reservationObligatoire(reservationId);
            reservation.setMotif(motif);
            return reservation;
        });
    }

    public void supprimerReservation(Long reservationId) {
        dansTransaction("Suppression de la reservation " + reservationId, () -> {
            Reservation reservation = reservationObligatoire(reservationId);
            Utilisateur utilisateur = reservation.getUtilisateur();
            if (utilisateur != null) {
                utilisateur.retirerReservation(reservation);
            }
            em.remove(reservation);
            return null;
        });
    }

    // ------------------------------------------------------------------
    // Lectures
    // ------------------------------------------------------------------

    public Reservation trouverReservation(Long reservationId) {
        return em.find(Reservation.class, reservationId);
    }

    public List<Reservation> listerReservations() {
        return em.createQuery("SELECT r FROM Reservation r ORDER BY r.dateDebut", Reservation.class)
                .getResultList();
    }

    /**
     * Requete JPQL de l'enonce : les reservations d'une salle apres une date donnee.
     * Les deux valeurs sont liees par {@code setParameter}, ce qui rend la requete
     * parametree donc insensible a l'injection SQL.
     */
    public List<Reservation> reservationsParSalleApres(String nomSalle, LocalDateTime date) {
        return em.createQuery(
                        "SELECT r FROM Reservation r "
                                + "WHERE r.salle.nom = :nomSalle AND r.dateDebut > :date "
                                + "ORDER BY r.dateDebut",
                        Reservation.class)
                .setParameter("nomSalle", nomSalle)
                .setParameter("date", date)
                .getResultList();
    }

    /**
     * Equivalent exact de {@link #reservationsParSalleApres(String, LocalDateTime)} ecrit
     * avec l'API Criteria. L'interet apparait des que les criteres sont optionnels : les
     * predicats s'ajoutent alors a une liste au lieu d'etre concatenes dans une chaine.
     */
    public List<Reservation> reservationsParSalleApresCriteria(String nomSalle, LocalDateTime date) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Reservation> cq = cb.createQuery(Reservation.class);
        Root<Reservation> root = cq.from(Reservation.class);

        Predicate predicat = cb.and(
                cb.equal(root.get("salle").get("nom"), nomSalle),
                cb.greaterThan(root.get("dateDebut"), date));

        cq.select(root).where(predicat).orderBy(cb.asc(root.get("dateDebut")));
        return em.createQuery(cq).getResultList();
    }

    /**
     * Recherche multi-criteres : chaque critere est optionnel (un {@code null} signifie
     * « pas de filtre »). C'est le cas d'usage typique de l'API Criteria.
     */
    public List<Reservation> rechercher(String nomSalle, String emailUtilisateur,
                                        StatutReservation statut, LocalDateTime apres) {
        return rechercher(nomSalle, emailUtilisateur, statut, apres, -1, -1);
    }

    /** Variante paginee : {@code taille <= 0} desactive la pagination. */
    public List<Reservation> rechercher(String nomSalle, String emailUtilisateur,
                                        StatutReservation statut, LocalDateTime apres,
                                        int page, int taille) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Reservation> cq = cb.createQuery(Reservation.class);
        Root<Reservation> root = cq.from(Reservation.class);

        List<Predicate> predicats = new ArrayList<>();
        if (nomSalle != null && !nomSalle.isEmpty()) {
            predicats.add(cb.equal(root.get("salle").get("nom"), nomSalle));
        }
        if (emailUtilisateur != null && !emailUtilisateur.isEmpty()) {
            predicats.add(cb.equal(root.get("utilisateur").get("email"), emailUtilisateur));
        }
        if (statut != null) {
            predicats.add(cb.equal(root.get("statut"), statut));
        }
        if (apres != null) {
            predicats.add(cb.greaterThan(root.get("dateDebut"), apres));
        }

        cq.select(root);
        if (!predicats.isEmpty()) {
            cq.where(cb.and(predicats.toArray(new Predicate[0])));
        }
        cq.orderBy(cb.asc(root.get("dateDebut")), cb.asc(root.get("id")));

        TypedQuery<Reservation> requete = em.createQuery(cq);
        if (taille > 0 && page >= 0) {
            requete.setFirstResult(page * taille);
            requete.setMaxResults(taille);
        }
        return requete.getResultList();
    }

    /**
     * Salles libres sur un creneau, d'une capacite minimale donnee.
     *
     * <p>La condition {@code NOT EXISTS} evite de remonter les salles puis de filtrer en
     * memoire : le tri et le filtrage sont faits par la base, seule la liste utile
     * traverse le reseau.</p>
     */
    public List<Salle> sallesDisponibles(LocalDateTime debut, LocalDateTime fin, int capaciteMin) {
        return em.createQuery(
                        "SELECT s FROM Salle s "
                                + "WHERE s.capacite >= :capacite "
                                + "AND NOT EXISTS (SELECT r FROM Reservation r "
                                + "                WHERE r.salle = s "
                                + "                  AND r.statut <> :annule "
                                + "                  AND r.dateDebut < :fin "
                                + "                  AND r.dateFin > :debut) "
                                + "ORDER BY s.capacite DESC, s.nom",
                        Salle.class)
                .setParameter("capacite", capaciteMin)
                .setParameter("annule", StatutReservation.ANNULEE)
                .setParameter("debut", debut)
                .setParameter("fin", fin)
                .getResultList();
    }

    /** Variante de {@link #sallesDisponibles} restreinte a une categorie d'equipement. */
    public List<Salle> sallesDisponiblesAvecEquipement(LocalDateTime debut, LocalDateTime fin,
                                                       int capaciteMin, String categorieEquipement) {
        return em.createQuery(
                        "SELECT DISTINCT s FROM Salle s JOIN s.equipements e "
                                + "WHERE e.categorie = :categorie "
                                + "AND s.capacite >= :capacite "
                                + "AND NOT EXISTS (SELECT r FROM Reservation r "
                                + "                WHERE r.salle = s "
                                + "                  AND r.statut <> :annule "
                                + "                  AND r.dateDebut < :fin "
                                + "                  AND r.dateFin > :debut) "
                                + "ORDER BY s.capacite DESC, s.nom",
                        Salle.class)
                .setParameter("categorie", categorieEquipement)
                .setParameter("capacite", capaciteMin)
                .setParameter("annule", StatutReservation.ANNULEE)
                .setParameter("debut", debut)
                .setParameter("fin", fin)
                .getResultList();
    }

    /** Reservations actives qui chevauchent le creneau demande. */
    public List<Reservation> conflitsPour(Long salleId, LocalDateTime debut, LocalDateTime fin) {
        return em.createQuery(
                        "SELECT r FROM Reservation r "
                                + "WHERE r.salle.id = :salleId "
                                + "AND r.statut <> :annule "
                                + "AND r.dateDebut < :fin "
                                + "AND r.dateFin > :debut "
                                + "ORDER BY r.dateDebut",
                        Reservation.class)
                .setParameter("salleId", salleId)
                .setParameter("annule", StatutReservation.ANNULEE)
                .setParameter("debut", debut)
                .setParameter("fin", fin)
                .getResultList();
    }

    public boolean estDisponible(Long salleId, LocalDateTime debut, LocalDateTime fin) {
        return conflitsPour(salleId, debut, fin).isEmpty();
    }

    /** Nombre de reservations actives d'une salle (JPQL scalaire). */
    public long compterReservationsActives(String nomSalle) {
        return em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.salle.nom = :nomSalle AND r.statut <> :annule",
                        Long.class)
                .setParameter("nomSalle", nomSalle)
                .setParameter("annule", StatutReservation.ANNULEE)
                .getSingleResult();
    }

    // ------------------------------------------------------------------
    // Controles metier
    // ------------------------------------------------------------------

    private void verifierDisponibilite(Long salleId, LocalDateTime debut, LocalDateTime fin,
                                       Long reservationExclueId) {
        List<Reservation> conflits = conflitsPour(salleId, debut, fin);
        for (Reservation conflit : conflits) {
            if (reservationExclueId != null && reservationExclueId.equals(conflit.getId())) {
                continue;
            }
            throw new ConflitReservationException(
                    "La salle " + salleId + " est deja reservee du " + conflit.getDateDebut()
                            + " au " + conflit.getDateFin(),
                    salleId, conflit.getId());
        }
    }

    private static void validerCreneau(LocalDateTime debut, LocalDateTime fin) {
        if (debut == null || fin == null) {
            throw new CapaciteDepasseeException("Les dates de debut et de fin sont obligatoires.");
        }
        if (!fin.isAfter(debut)) {
            throw new CapaciteDepasseeException("La date de fin doit etre posterieure a la date de debut.");
        }
    }

    private static void validerCapacite(Salle salle, int nombrePersonnes) {
        if (nombrePersonnes <= 0) {
            throw new CapaciteDepasseeException("Le nombre de personnes doit etre positif.");
        }
        if (nombrePersonnes > salle.getCapacite()) {
            throw new CapaciteDepasseeException("La salle " + salle.getNom() + " accueille au plus "
                    + salle.getCapacite() + " personnes, or " + nombrePersonnes + " sont demandees.");
        }
    }

    private Salle salleObligatoire(Long salleId) {
        Salle salle = salleId == null ? null : em.find(Salle.class, salleId);
        if (salle == null) {
            throw new CapaciteDepasseeException("Aucune salle avec l'identifiant " + salleId + ".");
        }
        return salle;
    }

    private Utilisateur utilisateurObligatoire(Long utilisateurId) {
        Utilisateur utilisateur = utilisateurId == null ? null : em.find(Utilisateur.class, utilisateurId);
        if (utilisateur == null) {
            throw new CapaciteDepasseeException(
                    "Aucun utilisateur avec l'identifiant " + utilisateurId + ".");
        }
        return utilisateur;
    }

    private Equipement equipementObligatoire(Long equipementId) {
        Equipement equipement = equipementId == null ? null : em.find(Equipement.class, equipementId);
        if (equipement == null) {
            throw new CapaciteDepasseeException(
                    "Aucun equipement avec l'identifiant " + equipementId + ".");
        }
        return equipement;
    }

    private Reservation reservationObligatoire(Long reservationId) {
        Reservation reservation = reservationId == null ? null : em.find(Reservation.class, reservationId);
        if (reservation == null) {
            throw new CapaciteDepasseeException(
                    "Aucune reservation avec l'identifiant " + reservationId + ".");
        }
        return reservation;
    }

    // ------------------------------------------------------------------
    // Transaction
    // ------------------------------------------------------------------

    /**
     * Execute un travail dans une transaction, en la creant si l'appelant n'en a pas
     * deja ouverte.
     *
     * <p>Le proprietaire de la transaction est celui qui l'a commencee : lui seul a le
     * droit de la valider ou de l'annuler. Un service appele depuis une transaction
     * existante y participe et se contente d'un {@code flush} ; en cas d'erreur il la
     * marque en {@code rollbackOnly} sans la fermer, la decision finale revenant a
     * l'appelant.</p>
     *
     * <p>{@code OptimisticLockException} est traitee a part : c'est le signal d'un
     * conflit d'acces concurrentiel detecte par {@code @Version}, pas d'un bug. Elle est
     * journalisee avec un message a destination de l'utilisateur puis propagee, car
     * masquer un echec d'ecriture serait pire que l'afficher.</p>
     */
    private <T> T dansTransaction(String libelle, Travail<T> travail) {
        EntityTransaction tx = em.getTransaction();
        boolean proprietaire = !tx.isActive();
        if (proprietaire) {
            tx.begin();
        }
        try {
            T resultat = travail.executer();
            em.flush();
            if (proprietaire) {
                tx.commit();
            }
            LOGGER.info(libelle + " : OK");
            return resultat;
        } catch (OptimisticLockException e) {
            annuler(tx, proprietaire);
            LOGGER.severe(MESSAGE_CONFLIT_OPTIMISTE + " (" + libelle + ")");
            throw e;
        } catch (RuntimeException e) {
            annuler(tx, proprietaire);
            LOGGER.log(Level.SEVERE, libelle + " : echec - " + e.getMessage(), e);
            throw e;
        }
    }

    private static void annuler(EntityTransaction tx, boolean proprietaire) {
        if (!tx.isActive()) {
            return;
        }
        if (proprietaire) {
            tx.rollback();
        } else {
            tx.setRollbackOnly();
        }
    }

    /** Travail transactionnel pouvant lever une exception d'execution. */
    @FunctionalInterface
    private interface Travail<T> {
        T executer();
    }
}
