package com.example.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.persistence.EntityManager;
import javax.persistence.EntityTransaction;
import javax.persistence.TypedQuery;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;

/**
 * Alimente la base avec un jeu de donnees realiste.
 *
 * <p>Les dates sont calculees par rapport a {@code LocalDate.now()} : un jeu de
 * donnees fige serait obsolete en quelques jours et rendrait les requetes de
 * demonstration ("reservations a venir") vides.</p>
 *
 * <p><strong>Une seule transaction proprietaire.</strong> Le sujet fait ouvrir une
 * {@code EntityTransaction} a l'interieur de {@code initData()} alors que l'appelant
 * ({@code MainApp}) detient deja l'{@code EntityManager}. Si l'appelant a lui aussi
 * ouvert une transaction, le second {@code begin()} leve
 * {@code IllegalStateException: Transaction already active}. Ici, la methode detecte
 * le cas et rejoint la transaction en cours au lieu d'en ouvrir une seconde.</p>
 */
public class DataInitializer {

    private static final Logger LOGGER = Logger.getLogger(DataInitializer.class.getName());

    private final EntityManager em;

    public DataInitializer(EntityManager em) {
        this.em = em;
    }

    /**
     * Cree le jeu de donnees si la base est vide.
     *
     * @return {@code true} si des donnees ont ete inserees, {@code false} si la base
     *         etait deja peuplee (appel idempotent, sur pour un redemarrage)
     */
    public boolean initData() {
        EntityTransaction tx = em.getTransaction();
        boolean proprietaire = !tx.isActive();
        if (proprietaire) {
            tx.begin();
        }
        try {
            if (!estVide()) {
                LOGGER.log(Level.INFO, "Base deja peuplee, initialisation ignoree");
                if (proprietaire) {
                    tx.rollback();
                }
                return false;
            }

            List<Equipement> equipements = creerEquipements();
            List<Salle> salles = creerSalles(equipements);
            List<Utilisateur> utilisateurs = creerUtilisateurs();
            List<Reservation> reservations = creerReservations(utilisateurs, salles);

            if (proprietaire) {
                tx.commit();
            } else {
                em.flush();
            }
            LOGGER.log(Level.INFO,
                    "Jeu de donnees initialise : {0} utilisateurs, {1} salles, "
                            + "{2} equipements, {3} reservations",
                    new Object[]{utilisateurs.size(), salles.size(),
                            equipements.size(), reservations.size()});
            return true;
        } catch (RuntimeException e) {
            if (proprietaire && tx.isActive()) {
                tx.rollback();
            }
            LOGGER.log(Level.SEVERE, "Echec de l'initialisation du jeu de donnees", e);
            throw e;
        }
    }

    /** Vrai si aucune donnee metier n'est presente. */
    public boolean estVide() {
        Long utilisateurs = em.createQuery("SELECT COUNT(u) FROM Utilisateur u", Long.class)
                .getSingleResult();
        return utilisateurs == null || utilisateurs == 0L;
    }

    /** Nombre de reservations enregistrees. */
    public long compterReservations() {
        return em.createQuery("SELECT COUNT(r) FROM Reservation r", Long.class).getSingleResult();
    }

    // ------------------------------------------------------------------
    // Jeu de donnees
    // ------------------------------------------------------------------

    private List<Equipement> creerEquipements() {
        List<Equipement> equipements = new ArrayList<>();
        equipements.add(new Equipement("Projecteur 4K", "VIDEO"));
        equipements.add(new Equipement("Systeme de visioconference", "VIDEO"));
        equipements.add(new Equipement("Tableau blanc", "MOBILIER"));
        equipements.add(new Equipement("Paperboard", "MOBILIER"));
        equipements.add(new Equipement("Poste de travail mobile", "INFORMATIQUE"));
        for (Equipement equipement : equipements) {
            em.persist(equipement);
        }
        return equipements;
    }

    private List<Salle> creerSalles(List<Equipement> equipements) {
        Salle salleA = new Salle("Salle A", 20, "Batiment A");
        salleA.setDescription("Salle de reunion principale, lumineuse, au premier etage.");
        salleA.ajouterEquipement(equipements.get(0));
        salleA.ajouterEquipement(equipements.get(2));

        Salle salleB = new Salle("Salle B", 12, "Batiment A");
        salleB.setDescription("Petite salle de travail en groupe.");
        salleB.ajouterEquipement(equipements.get(2));
        salleB.ajouterEquipement(equipements.get(3));

        Salle salleC = new Salle("Salle C", 8, "Batiment A");
        salleC.setDescription("Salle de visioconference insonorisee.");
        salleC.ajouterEquipement(equipements.get(1));

        Salle amphi = new Salle("Amphi 1", 120, "Batiment B");
        amphi.setDescription("Grand amphitheatre pour les cours magistraux.");
        amphi.ajouterEquipement(equipements.get(0));
        amphi.ajouterEquipement(equipements.get(1));

        Salle info1 = new Salle("Salle Info 1", 24, "Batiment B");
        info1.setDescription("Salle informatique, postes fixes et postes mobiles.");
        info1.ajouterEquipement(equipements.get(0));
        info1.ajouterEquipement(equipements.get(4));

        Salle info2 = new Salle("Salle Info 2", 24, "Batiment B");
        info2.setDescription("Salle informatique dediee aux travaux pratiques.");
        info2.ajouterEquipement(equipements.get(4));

        List<Salle> salles = Arrays.asList(salleA, salleB, salleC, amphi, info1, info2);
        for (Salle salle : salles) {
            em.persist(salle);
        }
        return salles;
    }

    private List<Utilisateur> creerUtilisateurs() {
        List<Utilisateur> utilisateurs = new ArrayList<>();
        utilisateurs.add(new Utilisateur("Alice Dupont", "alice.dupont@example.com", "0612345678"));
        utilisateurs.add(new Utilisateur("Bruno Leroy", "bruno.leroy@example.com", "0623456789"));
        utilisateurs.add(new Utilisateur("Chahine Amrani", "chahine.amrani@example.com", "0634567890"));
        utilisateurs.add(new Utilisateur("Dalia Benali", "dalia.benali@example.com", "0645678901"));
        utilisateurs.add(new Utilisateur("Elias Moreau", "elias.moreau@example.com", "0656789012"));
        for (Utilisateur utilisateur : utilisateurs) {
            em.persist(utilisateur);
        }
        return utilisateurs;
    }

    /**
     * Cree les reservations. Les creneaux d'une meme salle ne se chevauchent jamais :
     * le jeu de donnees doit representer un planning coherent. Le conflit est simule
     * explicitement dans {@code MainApp} et dans les tests.
     */
    private List<Reservation> creerReservations(List<Utilisateur> utilisateurs, List<Salle> salles) {
        LocalDate aujourdHui = LocalDate.now();
        LocalDateTime demain9h = aujourdHui.plusDays(1).atTime(9, 0);

        List<Reservation> reservations = new ArrayList<>();

        // Premiere reservation, exactement comme dans le sujet : dates dynamiques.
        LocalDateTime debutRes1 = LocalDateTime.now().plusDays(1);
        reservations.add(creerReservation(salles.get(0), utilisateurs.get(0),
                debutRes1, debutRes1.plusHours(2), 12, StatutReservation.CONFIRMEE,
                "Comite de pilotage"));

        reservations.add(creerReservation(salles.get(0), utilisateurs.get(1),
                demain9h.plusHours(3), demain9h.plusHours(5), 8, StatutReservation.CONFIRMEE,
                "Revue de sprint"));

        reservations.add(creerReservation(salles.get(0), utilisateurs.get(2),
                demain9h.plusDays(1), demain9h.plusDays(1).plusHours(1), 20,
                StatutReservation.EN_ATTENTE, "Cours de bases de donnees"));

        reservations.add(creerReservation(salles.get(1), utilisateurs.get(3),
                demain9h, demain9h.plusHours(2), 10, StatutReservation.CONFIRMEE,
                "Atelier UML"));

        reservations.add(creerReservation(salles.get(1), utilisateurs.get(4),
                demain9h.plusDays(2), demain9h.plusDays(2).plusHours(3), 6,
                StatutReservation.EN_ATTENTE, "Travaux pratiques"));

        reservations.add(creerReservation(salles.get(2), utilisateurs.get(0),
                demain9h.plusHours(1), demain9h.plusHours(2), 4, StatutReservation.CONFIRMEE,
                "Entretien annuel"));

        reservations.add(creerReservation(salles.get(2), utilisateurs.get(1),
                demain9h.plusDays(3), demain9h.plusDays(3).plusHours(2), 8,
                StatutReservation.CONFIRMEE, "Point projet international"));

        reservations.add(creerReservation(salles.get(3), utilisateurs.get(2),
                demain9h.plusDays(1), demain9h.plusDays(1).plusHours(2), 100,
                StatutReservation.CONFIRMEE, "Conference JPA et Hibernate"));

        reservations.add(creerReservation(salles.get(3), utilisateurs.get(3),
                demain9h.plusDays(4), demain9h.plusDays(4).plusHours(3), 80,
                StatutReservation.EN_ATTENTE, "Soutenance de projets"));

        reservations.add(creerReservation(salles.get(4), utilisateurs.get(4),
                demain9h, demain9h.plusHours(4), 24, StatutReservation.CONFIRMEE,
                "TP JPA - seance 1"));

        reservations.add(creerReservation(salles.get(4), utilisateurs.get(0),
                demain9h.plusDays(2), demain9h.plusDays(2).plusHours(4), 22,
                StatutReservation.EN_ATTENTE, "TP JPA - seance 2"));

        reservations.add(creerReservation(salles.get(5), utilisateurs.get(1),
                demain9h.plusHours(5), demain9h.plusHours(8), 18,
                StatutReservation.CONFIRMEE, "Hackathon interne"));

        // Une reservation passee et annulee : utile pour verifier qu'un filtre sur le
        // statut ou sur la date change bien le resultat.
        LocalDateTime hier = aujourdHui.minusDays(1).atTime(14, 0);
        Reservation annulee = creerReservation(salles.get(5), utilisateurs.get(3),
                hier, hier.plusHours(2), 10, StatutReservation.CONFIRMEE, "Reunion annulee");
        annulee.setStatut(StatutReservation.ANNULEE);
        reservations.add(annulee);

        return reservations;
    }

    private Reservation creerReservation(Salle salle, Utilisateur utilisateur,
                                         LocalDateTime debut, LocalDateTime fin,
                                         int nombrePersonnes, StatutReservation statut,
                                         String motif) {
        if (!fin.isAfter(debut)) {
            throw new IllegalArgumentException(
                    "Creneau invalide : la fin doit suivre le debut (" + debut + " -> " + fin + ")");
        }
        if (nombrePersonnes > salle.getCapacite()) {
            throw new IllegalArgumentException("Effectif " + nombrePersonnes
                    + " superieur a la capacite de " + salle.getNom() + " (" + salle.getCapacite() + ")");
        }
        Reservation reservation = new Reservation(salle, utilisateur, debut, fin, nombrePersonnes);
        reservation.setStatut(statut);
        reservation.setMotif(motif);
        utilisateur.ajouterReservation(reservation);
        em.persist(reservation);
        return reservation;
    }

    /** Retrouve un utilisateur par son email (pratique pour les demonstrations). */
    public Utilisateur trouverUtilisateur(String email) {
        TypedQuery<Utilisateur> requete = em.createQuery(
                "SELECT u FROM Utilisateur u WHERE u.email = :email", Utilisateur.class);
        requete.setParameter("email", email);
        List<Utilisateur> resultats = requete.getResultList();
        return resultats.isEmpty() ? null : resultats.get(0);
    }

    /** Retrouve une salle par son nom. */
    public Salle trouverSalle(String nom) {
        TypedQuery<Salle> requete = em.createQuery(
                "SELECT s FROM Salle s WHERE s.nom = :nom", Salle.class);
        requete.setParameter("nom", nom);
        List<Salle> resultats = requete.getResultList();
        return resultats.isEmpty() ? null : resultats.get(0);
    }
}
