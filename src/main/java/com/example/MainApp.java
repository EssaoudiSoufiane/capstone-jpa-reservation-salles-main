package com.example;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;
import com.example.service.CapaciteDepasseeException;
import com.example.service.ConflitReservationException;
import com.example.service.ReservationService;
import com.example.util.DataInitializer;
import com.example.util.DbConfig;
import com.example.util.JpaUtil;
import com.example.util.MigrationExecutor;
import com.example.util.PerformanceReport;
import com.example.util.SchemaMigrations;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.hibernate.stat.Statistics;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;

/**
 * Application console du capstone « Reservation de salles ».
 *
 * <p>Le {@code main} enchaine les douze etapes du sujet dans l'ordre ou elles doivent
 * s'executer : migrations du schema, initialisation du jeu de donnees, requetes JPQL et
 * Criteria, controle de conflit, verrouillage optimiste, cache de second niveau, puis
 * rapport de performance issu des statistiques Hibernate.</p>
 *
 * <p><strong>Ordre critique.</strong> {@link SchemaMigrations} est joue avant la creation
 * de l'{@code EntityManagerFactory} : Hibernate est configure en
 * {@code hbm2ddl.auto=validate} et refuse de demarrer sur un schema absent. Le
 * {@link MigrationExecutor} explicite de l'enonce est donc execute ici, puis
 * {@link JpaUtil} verifie a son tour le schema (appel idempotent, grace a la table
 * {@code schema_version}).</p>
 *
 * <p>Les libelles sont volontairement ecrits sans accents : la sortie de ce programme est
 * redirigee vers un fichier depuis un terminal Windows et les accents y seraient
 * re-encodes de facon imprevisible.</p>
 */
public final class MainApp {

    private static final Logger LOGGER = Logger.getLogger(MainApp.class.getName());

    /** Reference stable du jeu de donnees, utilisee par plusieurs sections. */
    private static final String SALLE_A = "Salle A";

    private MainApp() {
    }

    public static void main(String[] args) {
        configurerJournalisation();

        EntityManagerFactory emf = null;
        EntityManager em = null;
        try {
            titre("1. Migrations du schema");
            DbConfig config = DbConfig.charger();
            config.chargerDriver();
            MigrationExecutor executor = MigrationExecutor.depuisConfiguration(config);
            System.out.println("Base cible            : " + executor.getJdbcUrl());
            System.out.println("Versions connues      : " + SchemaMigrations.versions());
            List<String> instructions =
                    executor.lireInstructions(SchemaMigrations.SCRIPT_V2_0);
            System.out.println("Script " + SchemaMigrations.SCRIPT_V2_0 + " : "
                    + instructions.size() + " instruction(s) lue(s) depuis le classpath");
            for (String instruction : instructions) {
                System.out.println("    - " + instruction);
            }
            List<String> appliquees = SchemaMigrations.assurerSchema(executor);
            System.out.println("Migrations appliquees : "
                    + (appliquees.isEmpty() ? "aucune (schema deja a jour)" : appliquees));

            titre("2. Ouverture de la persistance");
            emf = JpaUtil.getEntityManagerFactory();
            em = emf.createEntityManager();
            System.out.println("Unite de persistance  : " + JpaUtil.UNITE_PERSISTANCE);
            System.out.println("EntityManager ouvert  : " + em.isOpen());

            titre("3. Jeu de donnees");
            DataInitializer initialiseur = new DataInitializer(em);
            boolean insere = initialiseur.initData();
            System.out.println("Donnees inserees      : " + insere
                    + (insere ? "" : " (base deja peuplee, initData est idempotent)"));
            System.out.println("Reservations en base  : " + initialiseur.compterReservations());

            ReservationService service = new ReservationService(em);
            Utilisateur alice = initialiseur.trouverUtilisateur("alice.dupont@example.com");
            Salle salleA = initialiseur.trouverSalle(SALLE_A);
            System.out.println("Salles disponibles    : " + compterSalles(service));
            System.out.println("Utilisateur de test   : " + alice.getNom()
                    + " <" + alice.getEmail() + ">");

            LocalDateTime depuis = LocalDate.now().atStartOfDay();
            LocalDateTime demain9h = LocalDate.now().plusDays(1).atTime(9, 0);

            titre("4. Requete JPQL parametree");
            List<Reservation> parJpql = service.reservationsParSalleApres(SALLE_A, depuis);
            System.out.println("reservationsParSalleApres(\"" + SALLE_A + "\", " + depuis + ")");
            afficherReservations(parJpql);

            titre("5. Requete Criteria equivalente");
            List<Reservation> parCriteria = service.reservationsParSalleApresCriteria(SALLE_A, depuis);
            System.out.println("reservationsParSalleApresCriteria(\"" + SALLE_A + "\", " + depuis + ")");
            afficherReservations(parCriteria);
            System.out.println("Resultats identiques  : " + parJpql.equals(parCriteria));

            titre("6. Recherche multi-criteres et pagination");
            List<Reservation> confirmees = service.rechercher(null, null,
                    StatutReservation.CONFIRMEE, depuis);
            System.out.println("Toutes les reservations confirmees a venir : " + confirmees.size());
            List<Reservation> page = service.rechercher(null, null, null, depuis, 0, 3);
            System.out.println("Page 1 (3 elements)   : " + page.size() + " resultat(s)");
            afficherReservations(page);

            titre("7. Salles disponibles sur un creneau");
            LocalDateTime debutLibre = LocalDate.now().plusDays(3).atTime(14, 0);
            LocalDateTime finLibre = debutLibre.plusHours(2);
            List<Salle> libres = service.sallesDisponibles(debutLibre, finLibre, 20);
            System.out.println("Creneau " + debutLibre + " -> " + finLibre + " (capacite >= 20)");
            for (Salle salle : libres) {
                System.out.println("    - " + salle.getNom() + " ("
                        + salle.getCapacite() + " places, " + salle.getBatiment() + ")");
            }

            titre("8. Conflit de reservation");
            Reservation existante = parJpql.isEmpty() ? null : parJpql.get(0);
            if (existante == null) {
                System.out.println("Aucune reservation de reference : section ignoree");
            } else {
                System.out.println("Reservation existante : #" + existante.getId()
                        + " " + existante.getDateDebut() + " -> " + existante.getDateFin());
                try {
                    service.creerReservation(existante.getSalle().getId(),
                            alice.getId(),
                            existante.getDateDebut().plusMinutes(30),
                            existante.getDateFin().plusMinutes(30),
                            2,
                            "Tentative en conflit");
                    System.out.println("ECHEC : le conflit n'a pas ete detecte");
                } catch (ConflitReservationException e) {
                    System.out.println("Conflit correctement refuse : " + e.getMessage());
                }
            }

            titre("9. Capacite depassee");
            try {
                service.creerReservation(salleA.getId(), alice.getId(),
                        demain9h.plusDays(30), demain9h.plusDays(30).plusHours(1),
                        salleA.getCapacite() + 1, "Tentative hors capacite");
                System.out.println("ECHEC : la capacite n'a pas ete controlee");
            } catch (CapaciteDepasseeException e) {
                System.out.println("Capacite correctement refusee : " + e.getMessage());
            }

            titre("10. Verrouillage optimiste (@Version)");
            demonstrerVerrouillageOptimiste(service, existante);

            titre("11. Cache de second niveau");
            demonstrerCacheSecondNiveau(salleA.getId());

            titre("12. Rapport de performance");
            new PerformanceReport(em).printReport();

            System.out.println();
            System.out.println("=== APPLICATION TERMINEE SANS ERREUR ===");
            LOGGER.info("Demonstration capstone terminee");
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Echec de la demonstration capstone", e);
            System.err.println("ECHEC : " + e.getMessage());
            throw e;
        } finally {
            if (em != null && em.isOpen()) {
                em.close();
            }
            if (emf != null && emf.isOpen()) {
                emf.close();
            }
            JpaUtil.close();
            LOGGER.info("Ressources liberees");
        }
    }

    /**
     * Reproduit un conflit d'ecriture concurrent : deux {@code EntityManager} chargent la
     * meme reservation (donc la meme version), le premier valide, le second echoue.
     *
     * <p>Le second echec remonte en {@link OptimisticLockException} : Hibernate detecte que
     * le {@code UPDATE ... WHERE version = ?} n'a touche aucune ligne. Le service annule la
     * transaction et propage l'exception, que l'appelant doit traiter comme un cas metier
     * normal et non comme une panne.</p>
     */
    private static void demonstrerVerrouillageOptimiste(ReservationService service,
                                                        Reservation reference) {
        if (reference == null) {
            System.out.println("Aucune reservation de reference : section ignoree");
            return;
        }
        Long id = reference.getId();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            Reservation vue1 = session1.find(Reservation.class, id);
            Reservation vue2 = session2.find(Reservation.class, id);
            System.out.println("Version lue par les deux sessions : "
                    + vue1.getVersion() + " / " + vue2.getVersion());

            new ReservationService(session1).modifierMotif(id, "Modification session 1");
            System.out.println("Session 1 validee, version en base : "
                    + lireVersion(id));

            try {
                new ReservationService(session2).modifierMotif(id, "Modification session 2");
                System.out.println("ECHEC : le conflit de version n'a pas ete detecte");
            } catch (OptimisticLockException e) {
                System.out.println("Conflit de version detecte : "
                        + ReservationService.MESSAGE_CONFLIT_OPTIMISTE);
            }
        } finally {
            session1.close();
            session2.close();
        }
        System.out.println("Motif conserve en base : " + lireMotif(id));
    }

    /**
     * Mesure l'apport du cache de second niveau : un premier {@code find} alimente le cache
     * (miss + put), un second {@code find} dans un {@code EntityManager} different le lit
     * (hit) sans toucher a la base.
     *
     * <p>Les compteurs sont lus en delta plutot que remis a zero : les statistiques
     * accumulees depuis le demarrage restent ainsi visibles dans le rapport de performance
     * final, qui doit refleter l'activite reelle de l'application.</p>
     */
    private static void demonstrerCacheSecondNiveau(Long salleId) {
        JpaUtil.evictSecondLevelCache();

        Statistics avant = JpaUtil.getStatistics();
        long succesAvant = avant.getSecondLevelCacheHitCount();
        long echecsAvant = avant.getSecondLevelCacheMissCount();
        long ecrituresAvant = avant.getSecondLevelCachePutCount();

        EntityManager premiere = JpaUtil.createEntityManager();
        try {
            Salle salle = premiere.find(Salle.class, salleId);
            System.out.println("Session 1 : " + salle.getNom() + " chargee depuis la base");
        } finally {
            premiere.close();
        }

        EntityManager seconde = JpaUtil.createEntityManager();
        try {
            Salle salle = seconde.find(Salle.class, salleId);
            System.out.println("Session 2 : " + salle.getNom() + " servie par le cache L2");
        } finally {
            seconde.close();
        }

        Statistics apres = JpaUtil.getStatistics();
        System.out.println("Succes cache L2 (delta)    : "
                + (apres.getSecondLevelCacheHitCount() - succesAvant));
        System.out.println("Echecs cache L2 (delta)    : "
                + (apres.getSecondLevelCacheMissCount() - echecsAvant));
        System.out.println("Ecritures cache L2 (delta) : "
                + (apres.getSecondLevelCachePutCount() - ecrituresAvant));
    }

    private static long compterSalles(ReservationService service) {
        return service.sallesDisponibles(LocalDateTime.now(),
                LocalDateTime.now().plusHours(1), 0).size();
    }

    private static int lireVersion(Long reservationId) {
        EntityManager em = JpaUtil.createEntityManager();
        try {
            return em.find(Reservation.class, reservationId).getVersion();
        } finally {
            em.close();
        }
    }

    private static String lireMotif(Long reservationId) {
        EntityManager em = JpaUtil.createEntityManager();
        try {
            return em.find(Reservation.class, reservationId).getMotif();
        } finally {
            em.close();
        }
    }

    private static void afficherReservations(List<Reservation> reservations) {
        if (reservations.isEmpty()) {
            System.out.println("    (aucun resultat)");
            return;
        }
        for (Reservation reservation : reservations) {
            System.out.println("    - #" + reservation.getId()
                    + " " + reservation.getSalle().getNom()
                    + " / " + reservation.getUtilisateur().getNom()
                    + " / " + reservation.getDateDebut()
                    + " -> " + reservation.getDateFin()
                    + " (" + reservation.getNombrePersonnes() + " pers., "
                    + reservation.getStatut() + ")");
        }
    }

    private static void titre(String libelle) {
        System.out.println();
        System.out.println("--- " + libelle + " ---");
    }

    /**
     * Reduit le bruit de Hibernate sans masquer le SQL : le sujet demande de voir les
     * requetes, pas les messages internes du moteur.
     */
    private static void configurerJournalisation() {
        Logger.getLogger("org.hibernate").setLevel(Level.WARNING);
        Logger.getLogger("org.hibernate.orm.deprecation").setLevel(Level.SEVERE);
        Logger.getLogger("org.hibernate.engine.internal.StatisticalLoggingSessionEventListener")
                .setLevel(Level.WARNING);
        Logger.getLogger("org.jboss.logging").setLevel(Level.WARNING);
        Logger.getLogger("org.ehcache").setLevel(Level.WARNING);
    }
}
