package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;
import com.example.util.DataInitializer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests du jeu de donnees de reference.
 *
 * <p>Ces tests verrouillent le contrat du jeu de donnees : ce sont les valeurs sur
 * lesquelles reposent les autres tests et le rapport de performance. Si quelqu'un
 * modifie {@code DataInitializer}, ces assertions disent exactement ce qui a bouge.</p>
 */
class DataInitializerTest extends AbstractJpaTest {

    private DataInitializer initialiseur() {
        return new DataInitializer(em);
    }

    // ------------------------------------------------------------------
    // Volume et idempotence
    // ------------------------------------------------------------------

    @Test
    @DisplayName("La base neuve est vide avant toute initialisation")
    void baseNeuve_estVide() {
        DataInitializer initialiseur = initialiseur();

        assertTrue(initialiseur.estVide());
        assertEquals(0L, initialiseur.compterReservations());
    }

    @Test
    @DisplayName("initData insere 5 equipements, 6 salles, 5 utilisateurs et 13 reservations")
    void initData_insereLeVolumeAttendu() {
        assertTrue(initialiseur().initData(), "la premiere initialisation doit inserer");

        assertEquals(5L, compter("SELECT COUNT(e) FROM Equipement e"));
        assertEquals(6L, compter("SELECT COUNT(s) FROM Salle s"));
        assertEquals(5L, compter("SELECT COUNT(u) FROM Utilisateur u"));
        assertEquals(13L, compter("SELECT COUNT(r) FROM Reservation r"));

        DataInitializer initialiseur = initialiseur();
        assertFalse(initialiseur.estVide());
        assertEquals(13L, initialiseur.compterReservations());
    }

    @Test
    @DisplayName("initData est idempotent : le second appel n'insere rien")
    void initData_estIdempotent() {
        assertTrue(initialiseur().initData());
        assertFalse(initialiseur().initData(),
                "une base deja peuplee ne doit pas etre reinitialisee");

        assertEquals(5L, compter("SELECT COUNT(e) FROM Equipement e"));
        assertEquals(6L, compter("SELECT COUNT(s) FROM Salle s"));
        assertEquals(5L, compter("SELECT COUNT(u) FROM Utilisateur u"));
        assertEquals(13L, compter("SELECT COUNT(r) FROM Reservation r"));
    }

    @Test
    @DisplayName("initData rejoint une transaction deja ouverte au lieu d'en demarrer une seconde")
    void initData_rejointUneTransactionExistante() {
        dansUneTransaction(() -> assertTrue(initialiseur().initData(),
                "l'appel doit reussir meme si l'appelant detient deja la transaction"));

        assertEquals(13L, compter("SELECT COUNT(r) FROM Reservation r"),
                "les donnees sont bien visibles apres le commit de l'appelant");
    }

    // ------------------------------------------------------------------
    // Utilisateurs
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Les cinq utilisateurs attendus sont presents avec leurs coordonnees")
    void utilisateurs_sontConformes() {
        initialiserDonnees();

        Map<String, String> attendus = new HashMap<>();
        attendus.put("alice.dupont@example.com", "Alice Dupont");
        attendus.put("bruno.leroy@example.com", "Bruno Leroy");
        attendus.put("chahine.amrani@example.com", "Chahine Amrani");
        attendus.put("dalia.benali@example.com", "Dalia Benali");
        attendus.put("elias.moreau@example.com", "Elias Moreau");

        List<Utilisateur> utilisateurs =
                em.createQuery("SELECT u FROM Utilisateur u", Utilisateur.class).getResultList();

        assertEquals(attendus.size(), utilisateurs.size());
        for (Utilisateur utilisateur : utilisateurs) {
            assertEquals(attendus.get(utilisateur.getEmail()), utilisateur.getNom(),
                    "nom inattendu pour " + utilisateur.getEmail());
            assertNotNull(utilisateur.getTelephone(),
                    "chaque utilisateur du jeu de donnees a un telephone");
        }

        assertEquals("0612345678", utilisateurParEmail("alice.dupont@example.com").getTelephone());
    }

    @Test
    @DisplayName("trouverUtilisateur retrouve par email et retourne null sinon")
    void trouverUtilisateur_retrouveOuRetourneNull() {
        initialiserDonnees();

        DataInitializer initialiseur = initialiseur();
        Utilisateur alice = initialiseur.trouverUtilisateur("alice.dupont@example.com");

        assertNotNull(alice);
        assertEquals("Alice Dupont", alice.getNom());
        assertNull(initialiseur.trouverUtilisateur("inconnu@example.com"),
                "un email absent doit retourner null, pas lever d'exception");
    }

    // ------------------------------------------------------------------
    // Salles et equipements
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Les six salles attendues sont presentes avec capacite, batiment et description")
    void salles_sontConformes() {
        initialiserDonnees();

        verifierSalle("Salle A", 20, "Batiment A");
        verifierSalle("Salle B", 12, "Batiment A");
        verifierSalle("Salle C", 8, "Batiment A");
        verifierSalle("Amphi 1", 120, "Batiment B");
        verifierSalle("Salle Info 1", 24, "Batiment B");
        verifierSalle("Salle Info 2", 24, "Batiment B");
    }

    @Test
    @DisplayName("trouverSalle retrouve par nom et retourne null sinon")
    void trouverSalle_retrouveOuRetourneNull() {
        initialiserDonnees();

        DataInitializer initialiseur = initialiseur();
        Salle amphi = initialiseur.trouverSalle("Amphi 1");

        assertNotNull(amphi);
        assertEquals(120, amphi.getCapacite());
        assertNull(initialiseur.trouverSalle("Salle Z"),
                "un nom absent doit retourner null, pas lever d'exception");
    }

    @Test
    @DisplayName("Les equipements sont repartis dans les trois categories attendues")
    void equipements_sontConformes() {
        initialiserDonnees();

        List<Equipement> equipements =
                em.createQuery("SELECT e FROM Equipement e ORDER BY e.nom", Equipement.class)
                        .getResultList();

        assertEquals(5, equipements.size());
        Map<String, String> categories = new HashMap<>();
        for (Equipement equipement : equipements) {
            categories.put(equipement.getNom(), equipement.getCategorie());
        }

        assertEquals("VIDEO", categories.get("Projecteur 4K"));
        assertEquals("VIDEO", categories.get("Systeme de visioconference"));
        assertEquals("MOBILIER", categories.get("Tableau blanc"));
        assertEquals("MOBILIER", categories.get("Paperboard"));
        assertEquals("INFORMATIQUE", categories.get("Poste de travail mobile"));
    }

    @Test
    @DisplayName("Chaque salle est equipee conformement au jeu de donnees")
    void salles_sontEquipeesCommePrevu() {
        initialiserDonnees();

        assertEquals(2, salleParNom("Salle A").getEquipements().size());
        assertEquals(2, salleParNom("Salle B").getEquipements().size());
        assertEquals(1, salleParNom("Salle C").getEquipements().size());
        assertEquals(2, salleParNom("Amphi 1").getEquipements().size());
        assertEquals(2, salleParNom("Salle Info 1").getEquipements().size());
        assertEquals(1, salleParNom("Salle Info 2").getEquipements().size());

        assertTrue(contientEquipement("Salle A", "Projecteur 4K"));
        assertTrue(contientEquipement("Salle A", "Tableau blanc"));
        assertTrue(contientEquipement("Salle B", "Tableau blanc"));
        assertTrue(contientEquipement("Salle B", "Paperboard"));
        assertTrue(contientEquipement("Salle C", "Systeme de visioconference"));
        assertTrue(contientEquipement("Amphi 1", "Projecteur 4K"));
        assertTrue(contientEquipement("Amphi 1", "Systeme de visioconference"));
        assertTrue(contientEquipement("Salle Info 1", "Projecteur 4K"));
        assertTrue(contientEquipement("Salle Info 1", "Poste de travail mobile"));
        assertTrue(contientEquipement("Salle Info 2", "Poste de travail mobile"));

        assertFalse(contientEquipement("Salle C", "Projecteur 4K"));
        assertFalse(contientEquipement("Salle Info 2", "Tableau blanc"));
    }

    @Test
    @DisplayName("L'association salle/equipement est navigable dans les deux sens")
    void associationSalleEquipement_estBidirectionnelle() {
        initialiserDonnees();

        Salle salleInfo1 = salleParNom("Salle Info 1");
        Equipement projecteur = em.createQuery(
                        "SELECT e FROM Equipement e WHERE e.nom = :nom", Equipement.class)
                .setParameter("nom", "Projecteur 4K")
                .getSingleResult();

        assertTrue(salleInfo1.getEquipements().contains(projecteur));
        assertTrue(projecteur.getSalles().contains(salleInfo1),
                "le cote inverse doit etre alimente : c'est ce qui rend les requetes "
                        + "sur e.categorie exploitables");
    }

    // ------------------------------------------------------------------
    // Reservations
    // ------------------------------------------------------------------

    @Test
    @DisplayName("La repartition des statuts est de 8 confirmees, 4 en attente et 1 annulee")
    void reservations_repartitionDesStatuts() {
        initialiserDonnees();

        assertEquals(8L, compter("SELECT COUNT(r) FROM Reservation r WHERE r.statut = :statut",
                "statut", StatutReservation.CONFIRMEE));
        assertEquals(4L, compter("SELECT COUNT(r) FROM Reservation r WHERE r.statut = :statut",
                "statut", StatutReservation.EN_ATTENTE));
        assertEquals(1L, compter("SELECT COUNT(r) FROM Reservation r WHERE r.statut = :statut",
                "statut", StatutReservation.ANNULEE));
    }

    @Test
    @DisplayName("Chaque reservation est rattachee a une salle et a un utilisateur")
    void reservations_sontToutesRattachees() {
        initialiserDonnees();

        List<Reservation> reservations = toutesLesReservations();
        assertEquals(13, reservations.size());

        for (Reservation reservation : reservations) {
            assertNotNull(reservation.getSalle(), "salle manquante : " + reservation);
            assertNotNull(reservation.getUtilisateur(), "utilisateur manquant : " + reservation);
            assertNotNull(reservation.getDateDebut());
            assertNotNull(reservation.getDateFin());
            assertTrue(reservation.getDateFin().isAfter(reservation.getDateDebut()),
                    "creneau incoherent : " + reservation);
            assertTrue(reservation.getNombrePersonnes() > 0);
            assertTrue(reservation.getNombrePersonnes() <= reservation.getSalle().getCapacite(),
                    "effectif superieur a la capacite : " + reservation);
            assertNotNull(reservation.getStatut());
            assertNotNull(reservation.getMotif(), "chaque reservation porte un motif");
        }
    }

    @Test
    @DisplayName("La reservation d'exemple de l'enonce est presente, datee dynamiquement")
    void reservations_reservationDExemple() {
        initialiserDonnees();

        Reservation exemple = em.createQuery(
                        "SELECT r FROM Reservation r "
                                + "WHERE r.motif = :motif AND r.salle.nom = :salle",
                        Reservation.class)
                .setParameter("motif", "Comite de pilotage")
                .setParameter("salle", "Salle A")
                .getSingleResult();

        assertEquals(12, exemple.getNombrePersonnes());
        assertEquals(StatutReservation.CONFIRMEE, exemple.getStatut());
        assertEquals("alice.dupont@example.com", exemple.getUtilisateur().getEmail());
        assertTrue(exemple.getDateDebut().isAfter(LocalDateTime.now()),
                "les dates du jeu de donnees sont dynamiques : elles doivent rester dans le futur");
        assertEquals(2L, exemple.duree().toHours());
    }

    @Test
    @DisplayName("La reservation annulee est passee : elle ne doit plus bloquer de creneau")
    void reservations_laReservationAnnuleeEstPassee() {
        initialiserDonnees();

        Reservation annulee = em.createQuery(
                        "SELECT r FROM Reservation r WHERE r.statut = :statut", Reservation.class)
                .setParameter("statut", StatutReservation.ANNULEE)
                .getSingleResult();

        assertEquals("Reunion annulee", annulee.getMotif());
        assertTrue(annulee.getDateFin().isBefore(LocalDateTime.now()),
                "le jeu de donnees place la reservation annulee dans le passe");
        assertEquals("Salle Info 2", annulee.getSalle().getNom());
    }

    @Test
    @DisplayName("Le hackathon dure 3 heures et la plus longue reservation du jeu de donnees en dure 4")
    void reservations_laPlusLongue() {
        initialiserDonnees();

        Reservation hackathon = em.createQuery(
                        "SELECT r FROM Reservation r WHERE r.motif = :motif", Reservation.class)
                .setParameter("motif", "Hackathon interne")
                .getSingleResult();

        // Le jeu de donnees ancre ce creneau sur demain 9 h + 5 h, soit 14 h -> 17 h.
        assertEquals(3L, hackathon.duree().toHours(),
                "le hackathon occupe Salle Info 2 de 14 h a 17 h");
        assertEquals(18, hackathon.getNombrePersonnes());
        assertEquals("Salle Info 2", hackathon.getSalle().getNom());
        assertEquals(hackathon.getDateDebut().toLocalDate(), hackathon.getDateFin().toLocalDate(),
                "le hackathon tient dans une seule journee");

        long dureeMax = toutesLesReservations().stream()
                .mapToLong(reservation -> reservation.duree().toHours())
                .max()
                .orElse(0L);

        assertEquals(4L, dureeMax,
                "les deux seances de TP JPA en Salle Info 1 sont les plus longues du jeu de donnees");
    }

    @Test
    @DisplayName("Les salles ancrees sur demain 9 h n'ont aucun chevauchement entre elles")
    void reservations_aucunChevauchementSurLesSallesAncrees() {
        initialiserDonnees();

        // Salle A est volontairement exclue : l'enonce impose pour elle des dates
        // relatives a l'instant courant (now().plusDays(1)), qui peuvent recouvrir
        // la plage fixe de la deuxieme reservation selon l'heure d'execution.
        List<Reservation> actives = em.createQuery(
                        "SELECT r FROM Reservation r "
                                + "WHERE r.statut <> :annule AND r.salle.nom <> :salleA "
                                + "ORDER BY r.salle.nom, r.dateDebut",
                        Reservation.class)
                .setParameter("annule", StatutReservation.ANNULEE)
                .setParameter("salleA", "Salle A")
                .getResultList();

        assertFalse(actives.isEmpty());
        for (int i = 1; i < actives.size(); i++) {
            Reservation precedente = actives.get(i - 1);
            Reservation courante = actives.get(i);
            if (!precedente.getSalle().getNom().equals(courante.getSalle().getNom())) {
                continue;
            }
            assertFalse(precedente.chevauche(courante.getDateDebut(), courante.getDateFin()),
                    "le jeu de donnees contient un chevauchement : " + precedente
                            + " / " + courante);
        }
    }

    // ------------------------------------------------------------------
    // Aides
    // ------------------------------------------------------------------

    private void verifierSalle(String nom, int capacite, String batiment) {
        Salle salle = salleParNom(nom);
        assertEquals(capacite, salle.getCapacite(), "capacite de " + nom);
        assertEquals(batiment, salle.getBatiment(), "batiment de " + nom);
        assertNotNull(salle.getDescription(), "description de " + nom
                + " : elle est ajoutee par la migration 2.0");
        assertFalse(salle.getDescription().isEmpty());
    }

    private boolean contientEquipement(String nomSalle, String nomEquipement) {
        for (Equipement equipement : salleParNom(nomSalle).getEquipements()) {
            if (nomEquipement.equals(equipement.getNom())) {
                return true;
            }
        }
        return false;
    }

    private long compter(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private long compter(String jpql, String parametre, Object valeur) {
        return em.createQuery(jpql, Long.class).setParameter(parametre, valeur).getSingleResult();
    }
}
