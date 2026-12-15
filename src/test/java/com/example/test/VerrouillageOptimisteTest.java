package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.model.Reservation;
import com.example.service.ReservationService;
import com.example.util.JpaUtil;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.persistence.EntityManager;
import javax.persistence.OptimisticLockException;

/**
 * Verrouillage optimiste avec {@code @Version} (etape 10 du sujet).
 *
 * <p>Le champ {@code @Version} fait porter par la base elle-meme la detection des
 * ecritures concurrentes : Hibernate emet un {@code UPDATE ... WHERE id = ? AND version = ?}
 * et, si aucune ligne n'est touchee, leve une {@link OptimisticLockException}. Aucun
 * verrou en base n'est necessaire, et deux utilisateurs peuvent lire la meme ligne
 * simultanement : seul le second ecrivain est rejete.</p>
 *
 * <p>Chaque test ouvre donc de <strong>vrais</strong> {@code EntityManager} concurrents
 * via {@link JpaUtil#createEntityManager()} : sans deux sessions distinctes, le cache de
 * premier niveau servirait la meme instance d'entite et le conflit ne serait jamais
 * detecte.</p>
 */
class VerrouillageOptimisteTest extends AbstractJpaTest {

    /** Motif unique dans le jeu de donnees, utilise comme ancre stable. */
    private static final String MOTIF_ANCRE = "Comite de pilotage";

    /** Reservation de reference, relue depuis une session fraiche. */
    private Reservation reservationAncre() {
        initialiserDonnees();
        em.clear();
        return em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif",
                        Reservation.class)
                .setParameter("motif", MOTIF_ANCRE)
                .getSingleResult();
    }

    /** Relit le motif en contournant tout cache de premier niveau. */
    private String lireMotif(Long id) {
        EntityManager session = JpaUtil.createEntityManager();
        try {
            return session.find(Reservation.class, id).getMotif();
        } finally {
            session.close();
        }
    }

    /** Relit la version en contournant tout cache de premier niveau. */
    private int lireVersion(Long id) {
        EntityManager session = JpaUtil.createEntityManager();
        try {
            return session.find(Reservation.class, id).getVersion();
        } finally {
            session.close();
        }
    }

    // ==================================================================
    // Lecture initiale
    // ==================================================================

    @Test
    @DisplayName("Une entite neuve demarre en version 0")
    void entiteNeuve_demarreEnVersionZero() {
        Reservation reference = reservationAncre();

        assertEquals(0, reference.getVersion(),
                "@Version est initialise a 0 a la premiere insertion");
        assertEquals(0, lireVersion(reference.getId()));
    }

    @Test
    @DisplayName("Deux sessions distinctes lisent la meme version")
    void deuxSessions_lisentLaMemeVersion() {
        Long id = reservationAncre().getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            Reservation vue1 = session1.find(Reservation.class, id);
            Reservation vue2 = session2.find(Reservation.class, id);

            assertNotNull(vue1);
            assertNotNull(vue2);
            assertEquals(0, vue1.getVersion());
            assertEquals(0, vue2.getVersion(),
                    "aucune ecriture n'a encore eu lieu : les deux vues sont a jour");
            assertEquals(vue1.getMotif(), vue2.getMotif());
            assertNotEquals(System.identityHashCode(vue1), System.identityHashCode(vue2),
                    "chaque session possede sa propre instance d'entite");
        } finally {
            session1.close();
            session2.close();
        }
    }

    // ==================================================================
    // Conflit d'ecriture
    // ==================================================================

    @Test
    @DisplayName("La session dont la version est perimee est rejetee")
    void sessionObsolete_estRejetee() {
        Long id = reservationAncre().getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            session1.find(Reservation.class, id);
            session2.find(Reservation.class, id);

            new ReservationService(session1).modifierMotif(id, "Modification session 1");

            assertThrows(OptimisticLockException.class,
                    () -> new ReservationService(session2).modifierMotif(id,
                            "Modification session 2"),
                    "la session 2 ecrit avec la version 0 alors que la base est en version 1");
        } finally {
            session1.close();
            session2.close();
        }
    }

    @Test
    @DisplayName("Une ecriture reussie incremente la version en base")
    void ecritureReussie_incrementeLaVersion() {
        Long id = reservationAncre().getId();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            Reservation vue = session.find(Reservation.class, id);
            assertEquals(0, vue.getVersion());

            new ReservationService(session).modifierMotif(id, "Modification unique");

            assertEquals(1, vue.getVersion(), "la version est incrementee dans l'entite geree");
            assertEquals(1, lireVersion(id), "et en base");
        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("Le conflit conserve la valeur gagnante et rejette la perdante")
    void conflit_conserveLaValeurGagnante() {
        Long id = reservationAncre().getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            session1.find(Reservation.class, id);
            session2.find(Reservation.class, id);

            new ReservationService(session1).modifierMotif(id, "Modification session 1");
            assertThrows(OptimisticLockException.class,
                    () -> new ReservationService(session2).modifierMotif(id,
                            "Modification session 2"));
        } finally {
            session1.close();
            session2.close();
        }

        assertEquals("Modification session 1", lireMotif(id),
                "l'ecriture validee est conservee");
        assertEquals(1, lireVersion(id),
                "la version n'a progresse qu'une fois : la seconde ecriture n'a rien modifie");
    }

    @Test
    @DisplayName("La session perdante voit toujours sa version perimee en memoire")
    void sessionPerdante_conserveSaVersionPerimee() {
        Long id = reservationAncre().getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            Reservation vue1 = session1.find(Reservation.class, id);
            Reservation vue2 = session2.find(Reservation.class, id);

            new ReservationService(session1).modifierMotif(id, "Modification session 1");
            assertThrows(OptimisticLockException.class,
                    () -> new ReservationService(session2).modifierMotif(id,
                            "Modification session 2"));

            assertEquals(1, vue1.getVersion(), "la session gagnante connait la nouvelle version");
            assertEquals(0, vue2.getVersion(),
                    "la session perdante garde l'instantane qu'elle avait lu : c'est cette "
                            + "divergence que Hibernate detecte");
        } finally {
            session1.close();
            session2.close();
        }
    }

    @Test
    @DisplayName("Deux lignes differentes ne se genent pas")
    void lignesDifferentes_neSeGenentPas() {
        initialiserDonnees();
        em.clear();

        Long premiere = em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif",
                        Reservation.class)
                .setParameter("motif", "Atelier UML")
                .getSingleResult()
                .getId();
        Long seconde = em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif",
                        Reservation.class)
                .setParameter("motif", "Entretien annuel")
                .getSingleResult()
                .getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            session1.find(Reservation.class, premiere);
            session2.find(Reservation.class, seconde);

            new ReservationService(session1).modifierMotif(premiere, "Atelier UML (v2)");
            new ReservationService(session2).modifierMotif(seconde, "Entretien annuel (v2)");
        } finally {
            session1.close();
            session2.close();
        }

        assertEquals("Atelier UML (v2)", lireMotif(premiere));
        assertEquals("Entretien annuel (v2)", lireMotif(seconde));
        assertEquals(1, lireVersion(premiere));
        assertEquals(1, lireVersion(seconde));
    }

    // ==================================================================
    // Lecture repetee
    // ==================================================================

    @Test
    @DisplayName("Relire la meme ligne dans une session ne modifie pas la version")
    void relectureDansLaMemeSession_neChangePasLaVersion() {
        Long id = reservationAncre().getId();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            Reservation premiere = session.find(Reservation.class, id);
            Reservation seconde = session.find(Reservation.class, id);

            assertTrue(premiere == seconde,
                    "le cache de premier niveau renvoie la meme instance");
            assertEquals(0, premiere.getVersion());
            assertEquals(0, lireVersion(id));
        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("La version progresse a chaque mise a jour successive")
    void versionsSuccessives_progressentUneParUne() {
        Long id = reservationAncre().getId();

        for (int attendu = 1; attendu <= 3; attendu++) {
            EntityManager session = JpaUtil.createEntityManager();
            try {
                new ReservationService(session).modifierMotif(id, "Revision " + attendu);
            } finally {
                session.close();
            }
            assertEquals(attendu, lireVersion(id), "apres la revision " + attendu);
        }

        assertEquals("Revision 3", lireMotif(id));
    }

    // ==================================================================
    // Contrat de message
    // ==================================================================

    @Test
    @DisplayName("Le message de conflit est celui prescrit par l'enonce")
    void messageDeConflit_estCeluiDeLEnonce() {
        assertEquals("Conflit détecté, veuillez réessayer.",
                ReservationService.MESSAGE_CONFLIT_OPTIMISTE,
                "le libelle accentue de l'etape 10 doit etre conserve tel quel");
    }
}
