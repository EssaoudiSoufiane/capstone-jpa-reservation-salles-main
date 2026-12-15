package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.util.JpaUtil;
import com.example.util.PerformanceReport;
import com.example.util.PerformanceReport.Mesures;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.persistence.EntityManager;

/**
 * Rapport de performance (etape 7 du sujet).
 *
 * <p>Les statistiques appartiennent au {@code SessionFactory} : elles ne sont donc
 * exploitables que si {@code hibernate.generate_statistics=true} figure dans la
 * persistence-unit. Chaque test remet les compteurs a zero juste avant l'operation
 * mesuree, ce qui rend les valeurs attendues deterministes.</p>
 *
 * <p>{@code Mesures} n'expose pas de constructeur public : il faut passer par
 * {@link PerformanceReport#mesurer()}, exactement comme le fait
 * {@code PerformanceReport.printReport()}.</p>
 */
class PerformanceReportTest extends AbstractJpaTest {

    /** Les quinze libelles du rapport, dans l'ordre de {@code Mesures.format()}. */
    private static final List<String> LIBELLES = Arrays.asList(
            "Requetes executees",
            "Cache L2 - succes",
            "Cache L2 - echecs",
            "Cache L2 - ecritures",
            "Transactions",
            "Temps total des requetes (ms)",
            "Requete la plus lente (ms)",
            "Taux de succes du cache L2",
            "Instructions JDBC preparees",
            "Entites chargees",
            "Entites inserees",
            "Entites mises a jour",
            "Collections chargees",
            "Cache de requetes - succes",
            "Cache de requetes - echecs");

    /** Prepare un jeu de donnees, vide les caches et remet les compteurs a zero. */
    private void preparerMesure() {
        initialiserDonnees();
        em.clear();
        JpaUtil.evictSecondLevelCache();
        JpaUtil.resetStatistics();
    }

    private Mesures mesurer() {
        return new PerformanceReport(em).mesurer();
    }

    /** Extrait la valeur associee a un libelle dans un rapport formate. */
    private static String valeurDe(String rapport, String libelle) {
        for (String ligne : rapport.split("\\R")) {
            int separateur = ligne.indexOf(" : ");
            if (separateur < 0) {
                continue;
            }
            if (ligne.substring(0, separateur).trim().equals(libelle)) {
                return ligne.substring(separateur + 3).trim();
            }
        }
        return null;
    }

    // ==================================================================
    // Lecture des compteurs
    // ==================================================================

    @Test
    @DisplayName("Un rapport lu juste apres la remise a zero ne contient que des zeros")
    void apresRemiseAZero_tousLesCompteursSontNuls() {
        preparerMesure();

        Mesures mesures = mesurer();

        assertEquals(0L, mesures.getRequetesExecutees());
        assertEquals(0L, mesures.getCacheL2Succes());
        assertEquals(0L, mesures.getCacheL2Echecs());
        assertEquals(0L, mesures.getCacheL2Ecritures());
        assertEquals(0L, mesures.getTransactions());
        assertEquals(0L, mesures.getTempsTotalRequetesMs());
        assertEquals(0L, mesures.getTempsMaxRequeteMs());
        assertEquals(0L, mesures.getInstructionsPreparees());
        assertEquals(0L, mesures.getEntitesChargees());
        assertEquals(0L, mesures.getEntitesInserees());
        assertEquals(0L, mesures.getEntitesMisesAJour());
        assertEquals(0L, mesures.getCollectionsChargees());
        assertEquals(0L, mesures.getCacheRequetesSucces());
        assertEquals(0L, mesures.getCacheRequetesEchecs());
        assertEquals(0.0, mesures.tauxSuccesCacheL2(), 0.0001);
    }

    @Test
    @DisplayName("Les compteurs ne sont jamais negatifs")
    void compteurs_jamaisNegatifs() {
        initialiserDonnees();
        JpaUtil.resetStatistics();

        service.creerEquipement("Webcam HD", "VIDEO");
        Mesures mesures = mesurer();

        assertTrue(mesures.getRequetesExecutees() >= 0L);
        assertTrue(mesures.getCacheL2Succes() >= 0L);
        assertTrue(mesures.getCacheL2Echecs() >= 0L);
        assertTrue(mesures.getCacheL2Ecritures() >= 0L);
        assertTrue(mesures.getTransactions() >= 0L);
        assertTrue(mesures.getTempsTotalRequetesMs() >= 0L);
        assertTrue(mesures.getTempsMaxRequeteMs() >= 0L);
        assertTrue(mesures.getInstructionsPreparees() >= 0L);
        assertTrue(mesures.getEntitesChargees() >= 0L);
        assertTrue(mesures.getEntitesInserees() >= 0L);
        assertTrue(mesures.getEntitesMisesAJour() >= 0L);
        assertTrue(mesures.getCollectionsChargees() >= 0L);
    }

    @Test
    @DisplayName("Une insertion est comptee comme une entite et une transaction")
    void insertion_estComptee() {
        preparerMesure();

        service.creerEquipement("Webcam HD", "VIDEO");

        Mesures mesures = mesurer();
        assertEquals(1L, mesures.getEntitesInserees(),
                "une seule entite a ete persistee");
        assertEquals(1L, mesures.getTransactions(),
                "le service ouvre sa propre transaction");
        assertTrue(mesures.getInstructionsPreparees() >= 1L,
                "l'insertion emet au moins une instruction JDBC");
    }

    @Test
    @DisplayName("Une requete JPQL est comptee et charge les entites de la base")
    void requeteJpql_estComptee() {
        preparerMesure();

        List<Salle> salles = em.createQuery("SELECT s FROM Salle s", Salle.class).getResultList();

        assertEquals(6, salles.size());
        Mesures mesures = mesurer();
        assertEquals(1L, mesures.getRequetesExecutees());
        assertTrue(mesures.getEntitesChargees() >= 6L,
                "les six salles viennent de la base : le cache L2 a ete vide avant la mesure");
        assertTrue(mesures.getInstructionsPreparees() >= 1L);
    }

    @Test
    @DisplayName("La traversee d'une association paresseuse charge une collection par entite")
    void collectionsParesseuses_sontComptees() {
        preparerMesure();

        List<Salle> salles = em.createQuery("SELECT s FROM Salle s", Salle.class).getResultList();
        for (Salle salle : salles) {
            salle.getEquipements().size();
        }

        Mesures mesures = mesurer();
        assertTrue(mesures.getCollectionsChargees() >= 6L,
                "les six salles possedent au moins un equipement : six collections sont chargees");
    }

    @Test
    @DisplayName("Une modification est comptee comme une entite mise a jour")
    void modification_estComptee() {
        preparerMesure();

        Long id = em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif",
                        Reservation.class)
                .setParameter("motif", "Comite de pilotage")
                .getSingleResult()
                .getId();
        em.clear();
        JpaUtil.resetStatistics();

        service.modifierMotif(id, "Comite de pilotage reporte");

        Mesures mesures = mesurer();
        assertTrue(mesures.getEntitesMisesAJour() >= 1L,
                "la reservation modifiee est comptee comme mise a jour");
        assertEquals(1L, mesures.getTransactions());
    }

    @Test
    @DisplayName("Un echec de cache de second niveau est compte avant le succes")
    void cacheL2_estCompteDansLeRapport() {
        preparerMesure();

        Long id = identifiantDeSalleA();
        em.clear();

        chargerDansUneSessionPropre(id);
        Mesures apresPremier = mesurer();
        assertEquals(1L, apresPremier.getCacheL2Echecs(),
                "la premiere session ne trouve rien dans la region d'entite");
        assertEquals(1L, apresPremier.getCacheL2Ecritures(),
                "l'entite lue est immediatement ecrite dans la region d'entite");

        chargerDansUneSessionPropre(id);
        Mesures apresSecond = mesurer();
        assertEquals(1L, apresSecond.getCacheL2Echecs(),
                "le second chargement n'est plus un echec");
        assertEquals(1L, apresSecond.getCacheL2Succes(),
                "le second chargement est servi par la region d'entite");
    }

    private void chargerDansUneSessionPropre(Long id) {
        EntityManager session = JpaUtil.createEntityManager();
        try {
            session.find(Salle.class, id);
        } finally {
            session.close();
        }
    }

    // ==================================================================
    // Taux de succes du cache de second niveau
    // ==================================================================

    @Test
    @DisplayName("Le taux de succes vaut zero quand aucune recherche n'a eu lieu")
    void tauxSucces_vautZeroSansRecherche() {
        preparerMesure();

        assertEquals(0.0, mesurer().tauxSuccesCacheL2(), 0.0001);
    }

    @Test
    @DisplayName("Le taux de succes est le rapport entre succes et recherches")
    void tauxSucces_estLeRapportSuccesSurTotal() {
        preparerMesure();

        Long id = identifiantDeSalleA();
        em.clear();

        chargerDansUneSessionPropre(id);
        chargerDansUneSessionPropre(id);
        chargerDansUneSessionPropre(id);

        Mesures mesures = mesurer();
        assertEquals(1L, mesures.getCacheL2Echecs());
        assertEquals(2L, mesures.getCacheL2Succes());
        assertEquals(2.0 / 3.0, mesures.tauxSuccesCacheL2(), 0.0001);
    }

    /**
     * Identifiant de {@code Salle A} obtenu par projection scalaire : la requete ne
     * materialise aucune entite, donc elle n'alimente pas la region de second niveau.
     * C'est la condition pour que le chargement mesure ensuite soit un vrai echec.
     */
    private Long identifiantDeSalleA() {
        return em.createQuery("SELECT s.id FROM Salle s WHERE s.nom = :nom", Long.class)
                .setParameter("nom", "Salle A")
                .getSingleResult();
    }

    @Test
    @DisplayName("Le taux de succes vaut un quand toutes les recherches touchent le cache")
    void tauxSucces_vautUnAvecUnCacheParfait() {
        preparerMesure();

        Long id = em.createQuery("SELECT s FROM Salle s WHERE s.nom = :nom", Salle.class)
                .setParameter("nom", "Salle B")
                .getSingleResult()
                .getId();
        em.clear();

        chargerDansUneSessionPropre(id);
        JpaUtil.resetStatistics();
        chargerDansUneSessionPropre(id);

        Mesures mesures = mesurer();
        assertEquals(0L, mesures.getCacheL2Echecs());
        assertTrue(mesures.getCacheL2Succes() >= 1L);
        assertEquals(1.0, mesures.tauxSuccesCacheL2(), 0.0001);
    }

    // ==================================================================
    // Mise en forme
    // ==================================================================

    @Test
    @DisplayName("Le rapport formate contient les quinze libelles attendus")
    void format_contientTousLesLibelles() {
        preparerMesure();

        String rapport = mesurer().format();

        for (String libelle : LIBELLES) {
            assertNotNull(valeurDe(rapport, libelle),
                    "libelle absent du rapport : " + libelle);
        }
    }

    @Test
    @DisplayName("Chaque ligne du rapport aligne sa valeur sur une colonne de largeur 36")
    void format_aligneLesValeurs() {
        preparerMesure();

        String rapport = mesurer().format();
        int lignes = 0;
        for (String ligne : rapport.split("\\R")) {
            if (ligne.isEmpty()) {
                continue;
            }
            assertEquals(36, ligne.indexOf(" : "),
                    "la valeur doit commencer en colonne 37 : " + ligne);
            lignes++;
        }
        assertEquals(LIBELLES.size(), lignes, "une ligne par libelle");
    }

    @Test
    @DisplayName("Le rapport formate exprime le taux de succes en pourcentage")
    void format_exprimeLeTauxEnPourcentage() {
        preparerMesure();

        String rapport = mesurer().format();

        assertEquals("0.0 %", valeurDe(rapport, "Taux de succes du cache L2"));
    }

    @Test
    @DisplayName("Le rapport formate separe le taux du bloc des compteurs")
    void format_separeLeTauxParUneLigneVide() {
        preparerMesure();

        String rapport = mesurer().format();

        assertTrue(rapport.contains("Requete la plus lente (ms)" + espaces(36 - "Requete la plus lente (ms)".length())
                        + " : 0" + System.lineSeparator() + System.lineSeparator()),
                "une ligne vide separe les compteurs du taux de succes");
    }

    private static String espaces(int nombre) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nombre; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }

    @Test
    @DisplayName("toString resume les compteurs principaux")
    void toString_resumeLesCompteurs() {
        preparerMesure();

        String resume = mesurer().toString();

        assertTrue(resume.startsWith("Mesures{"), resume);
        assertTrue(resume.contains("requetes="), resume);
        assertTrue(resume.contains("cacheL2Succes="), resume);
        assertTrue(resume.contains("transactions="), resume);
    }

    @Test
    @DisplayName("printReport ecrit la banniere et le cadre sur la sortie standard")
    void printReport_ecritSurLaSortieStandard() {
        preparerMesure();

        try (Capture capture = new Capture()) {
            new PerformanceReport(em).printReport();
            String sortie = capture.sortie();

            assertTrue(sortie.contains("=== RAPPORT DE PERFORMANCE ==="), sortie);
            assertTrue(sortie.contains("================================"), sortie);
            assertTrue(sortie.contains("Requetes executees"), sortie);
            assertTrue(sortie.contains("Entites inserees"), sortie);
            assertTrue(sortie.contains("Cache de requetes - echecs"), sortie);
        }
    }

    @Test
    @DisplayName("printReport n'ecrit rien sur la sortie d'erreur")
    void printReport_nEcritRienSurLaSortieDErreur() {
        preparerMesure();

        try (Capture capture = new Capture()) {
            new PerformanceReport(em).printReport();

            assertTrue(capture.erreur().isEmpty(), capture.erreur());
        }
    }

    @Test
    @DisplayName("Le rapport reflete une remise a zero des statistiques")
    void rapport_refleteLaRemiseAZero() {
        preparerMesure();
        service.creerEquipement("Micro-cravate", "VIDEO");
        assertTrue(mesurer().getEntitesInserees() >= 1L);

        JpaUtil.resetStatistics();

        assertEquals(0L, mesurer().getEntitesInserees(),
                "les statistiques Hibernate sont globales : les remettre a zero est le seul "
                        + "moyen de mesurer une operation isolee");
    }

    @Test
    @DisplayName("Le temps cumule des requetes couvre au moins la requete la plus lente")
    void tempsTotal_couvreLaRequeteLaPlusLente() {
        preparerMesure();

        em.createQuery("SELECT s FROM Salle s", Salle.class).getResultList();
        em.createQuery("SELECT u FROM com.example.model.Utilisateur u",
                com.example.model.Utilisateur.class).getResultList();

        Mesures mesures = mesurer();
        assertTrue(mesures.getTempsTotalRequetesMs() >= mesures.getTempsMaxRequeteMs(),
                "le total est la somme des temps par requete, le maximum en est un majorant bas");
        assertTrue(mesures.getRequetesExecutees() >= 2L);
    }
}
