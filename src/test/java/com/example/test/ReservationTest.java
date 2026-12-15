package com.example.test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;
import com.example.service.CapaciteDepasseeException;
import com.example.service.ConflitReservationException;
import com.example.service.ReservationService;
import com.example.util.DataInitializer;
import com.example.util.JpaUtil;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.EntityTransaction;
import javax.persistence.Persistence;

/**
 * Classe de tests demandee telle quelle par l'etape 4 du sujet
 * ({@code com.example.test.ReservationTest}, JUnit 5, {@code testCreateReservation()}).
 *
 * <p>Elle est volontairement ecrite « a la main », sans passer par
 * {@link AbstractJpaTest} : le sujet impose de construire l'{@code EntityManagerFactory}
 * soi-meme avec {@code Persistence.createEntityManagerFactory("ReservationPU")}, et
 * montre ainsi explicitement le cycle de vie complet
 * ({@code @BeforeAll} / {@code @BeforeEach} / {@code @AfterEach} / {@code @AfterAll}).
 * Les autres classes de tests, elles, heritent de {@link AbstractJpaTest} pour mutualiser
 * ce meme cycle de vie.</p>
 *
 * <p>Deux ecarts par rapport au texte du sujet, imposes par le fonctionnement reel de
 * Hibernate :</p>
 *
 * <ul>
 *   <li>{@code JpaUtil.getEntityManagerFactory()} est appele avant
 *       {@code Persistence.createEntityManagerFactory(...)}. Le sujet oublie que le
 *       schema doit exister avant la validation {@code hbm2ddl.auto=validate} ; c'est
 *       {@code JpaUtil} qui applique les migrations, dans le bon ordre.</li>
 *   <li>{@code em.find(Salle.class, 1L)} suppose une base deja peuplee. Le sujet ne
 *       fournit pas d'amorcage : on charge donc explicitement le jeu de donnees de
 *       reference avant de chercher la salle 1, et l'assertion documente ce
 *       prerequis.</li>
 * </ul>
 *
 * <p>Le sujet demande aussi de couvrir « les cas normaux <em>et</em> les cas d'erreur »
 * et de nettoyer la base apres chaque test : d'ou {@link #nettoyer()} en
 * {@code @AfterEach}, qui vide les tables et remet les compteurs d'identite a 1.</p>
 */
class ReservationTest {

    private static final Logger LOGGER = Logger.getLogger(ReservationTest.class.getName());

    private static EntityManagerFactory emf;

    private EntityManager em;

    @BeforeAll
    static void ouvrirPersistance() {
        // Garantit que les migrations sont appliquees avant la validation du schema.
        JpaUtil.getEntityManagerFactory();
        emf = Persistence.createEntityManagerFactory("ReservationPU");
        LOGGER.log(Level.INFO, "Unite de persistance ReservationPU ouverte pour ReservationTest");
    }

    @AfterAll
    static void fermerPersistance() {
        if (emf != null && emf.isOpen()) {
            emf.close();
            emf = null;
        }
        JpaUtil.close();
    }

    @BeforeEach
    void ouvrirSession() {
        // La base H2 en memoire est partagee par toute la JVM : on part d'un etat vide,
        // quel que soit l'ordre d'execution des classes de test.
        NettoyageBase.vider(emf);
        em = emf.createEntityManager();
    }

    @AfterEach
    void nettoyer() {
        if (em != null) {
            if (em.isOpen()) {
                em.close();
            }
            em = null;
        }
        JpaUtil.evictSecondLevelCache();
        emf.getCache().evictAll();
        NettoyageBase.vider(emf);
    }

    // ------------------------------------------------------------------
    // Cas normal : le test nomme par le sujet
    // ------------------------------------------------------------------

    @Test
    @DisplayName("testCreateReservation : une reservation persistee recoit un identifiant")
    void testCreateReservation() {
        new DataInitializer(em).initData();

        EntityTransaction tx = em.getTransaction();
        tx.begin();

        Utilisateur nouvelUtilisateur = new Utilisateur(
                "Farid Nasri", "farid.nasri@example.com", "0612345678");
        em.persist(nouvelUtilisateur);

        Salle salle = em.find(Salle.class, 1L);
        assertNotNull(salle, "la salle 1 doit exister : le jeu de donnees doit etre charge");

        LocalDateTime debut = LocalDateTime.now().plusDays(1);
        Reservation reservation = new Reservation(
                salle, nouvelUtilisateur, debut, debut.plusHours(2), 12);
        reservation.setMotif("Comite de pilotage");
        em.persist(reservation);

        tx.commit();

        assertNotNull(reservation.getId(), "IDENTITY doit avoir genere un identifiant");
        assertTrue(reservation.getId() > 0L, "l'identifiant genere est strictement positif");
        assertEquals(nouvelUtilisateur, reservation.getUtilisateur());
        assertEquals(salle, reservation.getSalle());
    }

    @Test
    @DisplayName("Une reservation persistee se relit dans une session neuve")
    void reservationPersistee_seRelitDansUneSessionNeuve() {
        new DataInitializer(em).initData();

        Long identifiant;
        EntityTransaction tx = em.getTransaction();
        tx.begin();
        Utilisateur bruno = new Utilisateur("Gaelle Petit", "gaelle.petit@example.com");
        em.persist(bruno);
        LocalDateTime debut = LocalDateTime.now().plusDays(10);
        Reservation reservation = new Reservation(
                em.find(Salle.class, 2L), bruno, debut, debut.plusHours(1), 4);
        em.persist(reservation);
        tx.commit();
        identifiant = reservation.getId();
        em.clear();

        EntityManager autre = emf.createEntityManager();
        try {
            Reservation relue = autre.find(Reservation.class, identifiant);
            assertNotNull(relue, "la reservation doit avoir ete commitee");
            assertEquals(StatutReservation.EN_ATTENTE, relue.getStatut(),
                    "le statut par defaut est EN_ATTENTE");
            assertEquals("Gaelle Petit", relue.getUtilisateur().getNom());
            assertEquals(1L, relue.duree().toHours());
        } finally {
            autre.close();
        }
    }

    // ------------------------------------------------------------------
    // Cas d'erreur
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Cas d'erreur : un creneau deja occupe est refuse")
    void casDErreur_creneauDejaOccupe() {
        new DataInitializer(em).initData();
        ReservationService service = new ReservationService(em);

        List<Reservation> existantes = service.reservationsParSalleApres(
                "Salle A", LocalDate.now().atStartOfDay());
        assertTrue(existantes.size() >= 2, "le jeu de donnees doit contenir des reservations Salle A");

        Reservation existante = existantes.get(0);
        Long salleId = existante.getSalle().getId();
        Long utilisateurId = existante.getUtilisateur().getId();
        LocalDateTime debut = existante.getDateDebut().plusMinutes(30);
        LocalDateTime fin = existante.getDateFin().plusMinutes(30);

        ConflitReservationException erreur = assertThrows(
                ConflitReservationException.class,
                () -> service.creerReservation(salleId, utilisateurId, debut, fin, 4, "Doublon"),
                "un chevauchement doit lever ConflitReservationException");

        assertEquals(salleId, erreur.getSalleId());
        assertEquals(existante.getId(), erreur.getReservationEnConflitId());
        assertTrue(erreur.getMessage().contains(" est deja reservee du "), erreur.getMessage());
    }

    @Test
    @DisplayName("Cas d'erreur : un effectif superieur a la capacite est refuse")
    void casDErreur_effectifSuperieurALaCapacite() {
        new DataInitializer(em).initData();
        ReservationService service = new ReservationService(em);

        Salle salleA = em.createQuery("SELECT s FROM Salle s WHERE s.nom = :nom", Salle.class)
                .setParameter("nom", "Salle A")
                .getSingleResult();
        Utilisateur alice = em.createQuery(
                        "SELECT u FROM Utilisateur u WHERE u.email = :email", Utilisateur.class)
                .setParameter("email", "alice.dupont@example.com")
                .getSingleResult();

        LocalDateTime debut = LocalDate.now().plusYears(1).atTime(10, 0);

        CapaciteDepasseeException erreur = assertThrows(
                CapaciteDepasseeException.class,
                () -> service.creerReservation(
                        salleA.getId(), alice.getId(), debut, debut.plusHours(1), 21, "Trop de monde"),
                "depasser la capacite doit lever CapaciteDepasseeException");

        assertEquals("La salle Salle A accueille au plus 20 personnes, "
                + "or 21 sont demandees.", erreur.getMessage());
    }

    @Test
    @DisplayName("Cas d'erreur : un creneau inverse est refuse")
    void casDErreur_creneauInverse() {
        new DataInitializer(em).initData();
        ReservationService service = new ReservationService(em);

        Long salleId = em.find(Salle.class, 1L).getId();
        Long utilisateurId = em.find(Utilisateur.class, 1L).getId();
        LocalDateTime debut = LocalDate.now().plusYears(1).atTime(10, 0);

        CapaciteDepasseeException erreur = assertThrows(
                CapaciteDepasseeException.class,
                () -> service.creerReservation(
                        salleId, utilisateurId, debut, debut.minusHours(1), 2, "Inverse"),
                "une date de fin anterieure doit etre refusee");

        assertEquals("La date de fin doit etre posterieure a la date de debut.",
                erreur.getMessage());
    }

    // ------------------------------------------------------------------
    // Isolation
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Le nettoyage apres chaque test laisse les tables metier vides")
    void nettoyage_laisseLesTablesVides() {
        assertEquals(0L, NettoyageBase.compter(emf, "reservations"));
        assertEquals(0L, NettoyageBase.compter(emf, "salles"));
        assertEquals(0L, NettoyageBase.compter(emf, "utilisateurs"));
        assertEquals(0L, NettoyageBase.compter(emf, "equipements"));
        assertEquals(0L, NettoyageBase.compter(emf, "salle_equipements"));

        new DataInitializer(em).initData();

        assertEquals(13L, NettoyageBase.compter(emf, "reservations"));
        assertEquals(6L, NettoyageBase.compter(emf, "salles"));
    }
}
