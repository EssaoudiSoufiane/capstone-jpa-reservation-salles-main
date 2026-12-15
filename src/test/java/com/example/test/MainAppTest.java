package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.example.MainApp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verification de bout en bout de la demonstration console (etape 8 du sujet).
 *
 * <p>{@code MainApp.main} ferme l'{@code EntityManagerFactory} partage et appelle
 * {@code JpaUtil.close()} : le nettoyage herite de {@link AbstractJpaTest} est donc
 * neutralise, et la reconstruction de l'{@code EntityManagerFactory} est laissee a
 * {@link AbstractJpaTest#preparer()} (le sujet ne garantit pas l'ordre des classes de
 * tests).</p>
 *
 * <p>La sortie est capturee avec {@link Capture} : les assertions portent donc sur le
 * texte reellement affiche par l'application.</p>
 */
class MainAppTest extends AbstractJpaTest {

    /** Les douze titres de section, dans l'ordre attendu. */
    private static final List<String> SECTIONS = Arrays.asList(
            "1. Migrations du schema",
            "2. Ouverture de la persistance",
            "3. Jeu de donnees",
            "4. Requete JPQL parametree",
            "5. Requete Criteria equivalente",
            "6. Recherche multi-criteres et pagination",
            "7. Salles disponibles sur un creneau",
            "8. Conflit de reservation",
            "9. Capacite depassee",
            "10. Verrouillage optimiste (@Version)",
            "11. Cache de second niveau",
            "12. Rapport de performance");

    @Override
    @org.junit.jupiter.api.AfterEach
    protected void liberer() {
        // MainApp ferme l'EntityManagerFactory : rien a liberer ici.
    }

    private String executer() {
        try (Capture capture = new Capture()) {
            MainApp.main(new String[0]);
            return capture.sortie();
        }
    }

    /** Extrait la valeur d'une ligne "libelle : valeur". */
    private static String valeurDe(String sortie, String libelle) {
        for (String ligne : sortie.split("\\R")) {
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

    /** Toutes les valeurs associees a un libelle, dans l'ordre d'apparition. */
    private static List<String> valeursDe(String sortie, String libelle) {
        List<String> valeurs = new ArrayList<>();
        for (String ligne : sortie.split("\\R")) {
            int separateur = ligne.indexOf(" : ");
            if (separateur < 0) {
                continue;
            }
            if (ligne.substring(0, separateur).trim().equals(libelle)) {
                valeurs.add(ligne.substring(separateur + 3).trim());
            }
        }
        return valeurs;
    }

    // ==================================================================
    // Deroulement general
    // ==================================================================

    @Test
    @DisplayName("La demonstration se deroule sans exception et affiche la banniere finale")
    void main_seDerouleSansErreur() {
        String sortie = executer();

        assertTrue(sortie.contains("=== APPLICATION TERMINEE SANS ERREUR ==="), sortie);
        assertFalse(sortie.contains("ECHEC"), "aucune section ne doit signaler un echec");
    }

    @Test
    @DisplayName("Les douze sections apparaissent dans l'ordre de l'enonce")
    void main_afficheLesDouzeSectionsDansLOrdre() {
        String sortie = executer();

        int position = -1;
        for (String section : SECTIONS) {
            String titre = "--- " + section + " ---";
            int suivante = sortie.indexOf(titre);
            assertTrue(suivante >= 0, "section absente : " + titre);
            assertTrue(suivante > position, "section hors ordre : " + titre);
            position = suivante;
        }
    }

    @Test
    @DisplayName("La sortie d'erreur ne contient aucune trace d'exception")
    void main_nEcritAucuneExceptionSurLaSortieDErreur() {
        try (Capture capture = new Capture()) {
            MainApp.main(new String[0]);

            String erreur = capture.erreur();
            assertFalse(erreur.contains("Exception"), erreur);
            assertFalse(erreur.contains("\tat "), erreur);
            assertFalse(erreur.contains("ECHEC"), erreur);
        }
    }

    // ==================================================================
    // Sections 1 a 3 : migrations, persistance, jeu de donnees
    // ==================================================================

    @Test
    @DisplayName("La section 1 decrit la base, les scripts et l'etat des migrations")
    void section1_decritLesMigrations() {
        String sortie = executer();

        assertEquals("jdbc:h2:mem:reservation;DB_CLOSE_DELAY=-1", valeurDe(sortie, "Base cible"));
        assertEquals("[1.0, 2.0]", valeurDe(sortie, "Versions connues"));
        assertTrue(sortie.contains("Script db/migration/v2_0__add_description_and_index.sql : "
                + "2 instruction(s) lue(s) depuis le classpath"), sortie);
        assertEquals("aucune (schema deja a jour)", valeurDe(sortie, "Migrations appliquees"),
                "le schema a deja ete migre par AbstractJpaTest, assurerSchema est idempotent");
        assertTrue(sortie.contains("    - ALTER TABLE salles ADD COLUMN description VARCHAR(255)"),
                sortie);
        assertTrue(sortie.contains("    - CREATE UNIQUE INDEX idx_utilisateur_email "
                + "ON utilisateurs (email)"), sortie);
    }

    @Test
    @DisplayName("La section 2 ouvre l'unite de persistance RESOURCE_LOCAL")
    void section2_ouvreLaPersistance() {
        String sortie = executer();

        assertEquals("ReservationPU", valeurDe(sortie, "Unite de persistance"));
        assertEquals("true", valeurDe(sortie, "EntityManager ouvert"));
    }

    @Test
    @DisplayName("La section 3 insere le jeu de donnees et retrouve la reference attendue")
    void section3_insereLeJeuDeDonnees() {
        String sortie = executer();

        assertEquals("true", valeurDe(sortie, "Donnees inserees"));
        assertEquals("13", valeurDe(sortie, "Reservations en base"));
        assertEquals("6", valeurDe(sortie, "Salles disponibles"));
        assertEquals("Alice Dupont <alice.dupont@example.com>",
                valeurDe(sortie, "Utilisateur de test"));
    }

    // ==================================================================
    // Sections 4 a 7 : requetes
    // ==================================================================

    @Test
    @DisplayName("Les sections 4 et 5 comparent la requete JPQL et son equivalent Criteria")
    void sections4et5_comparentJpqlEtCriteria() {
        String sortie = executer();

        assertTrue(sortie.contains("reservationsParSalleApres(\"Salle A\", "), sortie);
        assertTrue(sortie.contains("reservationsParSalleApresCriteria(\"Salle A\", "), sortie);
        assertEquals("true", valeurDe(sortie, "Resultats identiques"));
    }

    @Test
    @DisplayName("La section 6 affiche le compte de confirmees et une page de trois elements")
    void section6_filtreEtPagine() {
        String sortie = executer();

        assertEquals("8", valeurDe(sortie,
                "Toutes les reservations confirmees a venir"));
        assertEquals("3 resultat(s)", valeurDe(sortie, "Page 1 (3 elements)"));
    }

    @Test
    @DisplayName("La section 7 liste des salles libres triees par capacite decroissante")
    void section7_listeLesSallesDisponibles() {
        String sortie = executer();

        assertTrue(sortie.contains("(capacite >= 20)"), sortie);

        List<String> salles = new ArrayList<>();
        for (String ligne : sortie.split("\\R")) {
            String nettoyee = ligne.trim();
            if (nettoyee.matches("- .+ \\(\\d+ places, .+\\)")) {
                salles.add(nettoyee.substring(2));
            }
        }
        assertFalse(salles.isEmpty(), "au moins une salle doit etre proposee");
        assertTrue(salles.get(0).startsWith("Amphi 1"), salles.toString());
    }

    // ==================================================================
    // Sections 8 et 9 : cas d'erreur metier
    // ==================================================================

    @Test
    @DisplayName("La section 8 refuse un chevauchement de reservation")
    void section8_refuseUnConflit() {
        String sortie = executer();

        assertTrue(sortie.contains("Reservation existante : #"), sortie);
        String message = valeurDe(sortie, "Conflit correctement refuse");
        assertNotNull(message, sortie);
        assertTrue(message.startsWith("La salle "), message);
        assertTrue(message.contains(" est deja reservee du "), message);
        assertTrue(message.contains(" au "), message);
    }

    @Test
    @DisplayName("La section 9 refuse un effectif superieur a la capacite")
    void section9_refuseUneCapaciteDepassee() {
        String sortie = executer();

        assertEquals("La salle Salle A accueille au plus 20 personnes, "
                + "or 21 sont demandees.", valeurDe(sortie, "Capacite correctement refusee"));
    }

    // ==================================================================
    // Sections 10 et 11 : verrouillage optimiste et cache L2
    // ==================================================================

    @Test
    @DisplayName("La section 10 montre le conflit de version entre deux sessions")
    void section10_demontreLeVerrouillageOptimiste() {
        String sortie = executer();

        assertEquals("0 / 0", valeurDe(sortie, "Version lue par les deux sessions"));
        assertEquals("1", valeurDe(sortie, "Session 1 validee, version en base"));
        assertEquals("Conflit détecté, veuillez réessayer.",
                valeurDe(sortie, "Conflit de version detecte"));
        assertEquals("Modification session 1", valeurDe(sortie, "Motif conserve en base"),
                "la valeur du gagnant est conservee, la session perdante est rejetee");
    }

    @Test
    @DisplayName("La section 11 montre que le second chargement vient du cache L2")
    void section11_demontreLeCacheDeSecondNiveau() {
        String sortie = executer();

        assertEquals("Salle A chargee depuis la base", valeurDe(sortie, "Session 1"));
        assertEquals("Salle A servie par le cache L2", valeurDe(sortie, "Session 2"));
        assertEquals("1", valeurDe(sortie, "Succes cache L2 (delta)"));
        assertEquals("1", valeurDe(sortie, "Echecs cache L2 (delta)"));
        assertEquals("1", valeurDe(sortie, "Ecritures cache L2 (delta)"));
    }

    // ==================================================================
    // Section 12 : rapport de performance
    // ==================================================================

    @Test
    @DisplayName("La section 12 imprime le rapport de performance en dernier")
    void section12_imprimeLeRapportDePerformance() {
        String sortie = executer();

        int rapport = sortie.indexOf("=== RAPPORT DE PERFORMANCE ===");
        int banniere = sortie.indexOf("=== APPLICATION TERMINEE SANS ERREUR ===");
        assertTrue(rapport > 0, sortie);
        assertTrue(banniere > rapport, "le rapport precede la banniere finale");

        assertTrue(sortie.contains("Requetes executees"), sortie);
        assertTrue(sortie.contains("Cache L2 - succes"), sortie);
        assertTrue(sortie.contains("Transactions"), sortie);
        assertTrue(sortie.contains("Taux de succes du cache L2"), sortie);
        assertTrue(sortie.contains("Entites inserees"), sortie);
        assertTrue(sortie.contains("Cache de requetes - echecs"), sortie);
    }

    @Test
    @DisplayName("Le rapport final n'est pas mis a zero : il reflete l'activite de la demo")
    void section12_leRapportNEstPasMisAZero() {
        String sortie = executer();

        assertTrue(Long.parseLong(valeurDe(sortie, "Requetes executees")) > 0L,
                "la demonstration a necessairement emis des requetes");
        assertTrue(Long.parseLong(valeurDe(sortie, "Entites inserees")) >= 13L,
                "le jeu de donnees represente au moins treize reservations");
        assertTrue(Long.parseLong(valeurDe(sortie, "Transactions")) > 0L);
    }

    @Test
    @DisplayName("Le rapport final compte les succes du cache de second niveau")
    void section12_leRapportCompteLeCacheL2() {
        String sortie = executer();

        List<String> succes = valeursDe(sortie, "Cache L2 - succes");
        assertEquals(1, succes.size(), "le rapport contient une seule ligne de succes L2");
        assertTrue(Long.parseLong(succes.get(0)) >= 1L,
                "la section 11 a provoque au moins un succes de cache");
    }
}
