package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import com.example.util.DbConfig;
import com.example.util.MigrationExecutor;
import com.example.util.SchemaMigrations;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests de l'executeur de migrations.
 *
 * <p>Deux niveaux :</p>
 *
 * <ul>
 *   <li>le <strong>decoupage</strong> d'un script, teste sur des chaines en memoire —
 *       c'est la partie la plus fragile, un script SQL n'etant pas un langage ligne a
 *       ligne ;</li>
 *   <li>l'<strong>execution</strong> reelle sur la base H2, avec les scripts du
 *       classpath et une fixture jetable.</li>
 * </ul>
 */
class MigrationExecutorTest extends AbstractJpaTest {

    private static final String SCRIPT_JETABLE = "db/migration/test__table_jetable.sql";
    private static final String SCRIPT_ECHEC = "db/migration/test__echec.sql";

    private MigrationExecutor executeur() {
        return MigrationExecutor.depuisConfiguration(DbConfig.charger());
    }

    // ------------------------------------------------------------------
    // Decoupage
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Une instruction terminee par un point-virgule devient une instruction")
    void decouperInstructions_instructionUnique() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "ALTER TABLE salles ADD COLUMN description VARCHAR(255);");

        assertEquals(1, instructions.size());
        assertEquals("ALTER TABLE salles ADD COLUMN description VARCHAR(255)", instructions.get(0));
    }

    @Test
    @DisplayName("Plusieurs instructions sur la meme ligne sont separees")
    void decouperInstructions_plusieursInstructionsSurUneLigne() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "CREATE TABLE t (id INT); INSERT INTO t VALUES (1); DROP TABLE t;");

        assertEquals(3, instructions.size());
        assertEquals("CREATE TABLE t (id INT)", instructions.get(0));
        assertEquals("INSERT INTO t VALUES (1)", instructions.get(1));
        assertEquals("DROP TABLE t", instructions.get(2));
    }

    @Test
    @DisplayName("Une instruction qui s'etale sur plusieurs lignes reste une seule instruction")
    void decouperInstructions_instructionSurPlusieursLignes() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "CREATE TABLE t (\n    id BIGINT NOT NULL,\n    nom VARCHAR(50)\n);");

        assertEquals(1, instructions.size());
        assertTrue(instructions.get(0).startsWith("CREATE TABLE t ("),
                "le debut de l'instruction est conserve");
        assertTrue(instructions.get(0).endsWith(")"),
                "la parenthese fermante appartient a l'instruction");
        assertFalse(instructions.get(0).endsWith(";"),
                "le point-virgule separateur est retire");
    }

    @Test
    @DisplayName("Les commentaires de ligne sont retires")
    void decouperInstructions_commentairesDeLigne() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "-- un commentaire seul\n"
                        + "CREATE TABLE t (id INT); -- commentaire en fin de ligne\n"
                        + "-- autre commentaire\n"
                        + "DROP TABLE t;");

        assertEquals(2, instructions.size());
        assertEquals("CREATE TABLE t (id INT)", instructions.get(0));
        assertEquals("DROP TABLE t", instructions.get(1));
    }

    @Test
    @DisplayName("Un commentaire de ligne ne doit pas avaler la suite de l'instruction")
    void decouperInstructions_commentaireDeLigneAuMilieuDuneInstruction() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "CREATE TABLE t ( -- la cle primaire\n    id INT\n);");

        assertEquals(1, instructions.size());
        // Le commentaire coupe la ligne en laissant un espace : on compare donc a
        // espaces normalises, l'essentiel etant que la suite de l'instruction survive.
        assertEquals("CREATE TABLE t ( id INT )", instructions.get(0).replaceAll("\\s+", " "));
        assertTrue(instructions.get(0).contains("id INT"),
                "la suite de l'instruction survit au commentaire");
    }

    @Test
    @DisplayName("Les commentaires de bloc, meme multilignes, sont retires")
    void decouperInstructions_commentairesDeBloc() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "/* premier bloc\ndeuxieme ligne du bloc */\n"
                        + "CREATE TABLE t (id INT); /* bloc sur une ligne */ DROP TABLE t;");

        assertEquals(2, instructions.size());
        assertEquals("CREATE TABLE t (id INT)", instructions.get(0));
        assertEquals("DROP TABLE t", instructions.get(1));
    }

    @Test
    @DisplayName("Les lignes vides et les scripts vides ne produisent aucune instruction")
    void decouperInstructions_ignoreLeVide() {
        assertTrue(MigrationExecutor.decouperInstructions("").isEmpty());
        assertTrue(MigrationExecutor.decouperInstructions("\n\n   \n\t\n").isEmpty());
        assertTrue(MigrationExecutor.decouperInstructions("-- que des commentaires\n").isEmpty());
    }

    @Test
    @DisplayName("Une derniere instruction sans point-virgule est acceptee")
    void decouperInstructions_derniereInstructionSansPointVirgule() {
        List<String> instructions = MigrationExecutor.decouperInstructions(
                "CREATE TABLE t (id INT);\nDROP TABLE t");

        assertEquals(2, instructions.size());
        assertEquals("DROP TABLE t", instructions.get(1));
    }

    // ------------------------------------------------------------------
    // Lecture depuis le classpath
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Les scripts livres sont lus depuis le classpath")
    void lireInstructions_scriptsLivres() {
        MigrationExecutor executeur = executeur();

        List<String> initial = executeur.lireInstructions(SchemaMigrations.SCRIPT_V1_0);
        List<String> v2 = executeur.lireInstructions(SchemaMigrations.SCRIPT_V2_0);

        assertEquals(11, initial.size(),
                "le script initial porte 11 instructions : 5 tables et 6 contraintes");
        assertEquals(5L, initial.stream()
                        .filter(instruction -> instruction.toUpperCase().startsWith("CREATE TABLE"))
                        .count(),
                "le script initial cree les 5 tables metier");
        assertEquals(2, v2.size(),
                "le script 2.0 ajoute la colonne description et l'index unique sur email");
        assertTrue(initial.get(0).toUpperCase().startsWith("CREATE TABLE"));
        assertTrue(v2.get(0).toUpperCase().contains("ALTER TABLE SALLES"));
        assertTrue(v2.get(0).toUpperCase().contains("DESCRIPTION"));
        assertTrue(v2.get(1).toUpperCase().contains("CREATE UNIQUE INDEX"));
    }

    @Test
    @DisplayName("Un script absent du classpath leve une IllegalArgumentException explicite")
    void lireInstructions_scriptAbsent() {
        IllegalArgumentException erreur = assertThrows(IllegalArgumentException.class,
                () -> executeur().lireInstructions("db/migration/inexistant.sql"));

        assertTrue(erreur.getMessage().contains("db/migration/inexistant.sql"),
                "le message nomme le script manquant : " + erreur.getMessage());
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    @Test
    @DisplayName("executeMigration joue toutes les instructions d'un script et retourne la liste")
    void executeMigration_joueToutesLesInstructions() {
        MigrationExecutor executeur = executeur();

        List<String> instructions = executeur.executeMigration(SCRIPT_JETABLE);

        assertEquals(5, instructions.size(),
                "la fixture contient 5 instructions, commentaires exclus");
        assertFalse(executeur.tableExiste("table_jetable"),
                "la derniere instruction du script supprime la table");
    }

    @Test
    @DisplayName("Un script qui echoue annule la transaction : les donnees non validees disparaissent")
    void executeMigration_annuleEnCasDEchec() {
        MigrationExecutor executeur = executeur();

        IllegalStateException erreur = assertThrows(IllegalStateException.class,
                () -> executeur.executeMigration(SCRIPT_ECHEC));

        assertTrue(erreur.getMessage().contains(SCRIPT_ECHEC),
                "le message nomme le script fautif : " + erreur.getMessage());
        assertEquals(0L, compterLignes(executeur, "table_rollback"),
                "la ligne inseree avant l'erreur a bien ete annulee : la transaction a ete "
                        + "rollbackee");
        assertTrue(executeur.tableExiste("table_rollback"),
                "H2 valide implicitement le DDL : la table creee par la fixture survit au "
                        + "rollback, seules les donnees sont transactionnelles");
    }

    @Test
    @DisplayName("La table de suivi des versions est creee et renseignee par SchemaMigrations")
    void tableDeVersion_estRenseignee() {
        MigrationExecutor executeur = executeur();

        assertTrue(executeur.tableExiste(MigrationExecutor.TABLE_VERSION));
        assertTrue(executeur.migrationAppliquee(SchemaMigrations.VERSION_V1_0));
        assertTrue(executeur.migrationAppliquee(SchemaMigrations.VERSION_V2_0));
        assertFalse(executeur.migrationAppliquee("9.9"));
    }

    @Test
    @DisplayName("assurerSchema est idempotent : la seconde passe ne rejoue rien")
    void assurerSchema_estIdempotent() {
        MigrationExecutor executeur = executeur();

        List<String> rejouees = SchemaMigrations.assurerSchema(executeur);

        assertTrue(rejouees.isEmpty(),
                "les deux versions sont deja marquees appliquees, rien ne doit etre rejoue");
    }

    @Test
    @DisplayName("Le catalogue de migrations est ordonne et non vide")
    void catalogueDeMigrations_estOrdonne() {
        List<String> versions = SchemaMigrations.versions();
        List<String> scripts = SchemaMigrations.scripts();

        assertEquals(versions.size(), scripts.size(),
                "chaque version a exactement un script");
        assertEquals(2, versions.size());
        assertEquals(SchemaMigrations.VERSION_V1_0, versions.get(0));
        assertEquals(SchemaMigrations.VERSION_V2_0, versions.get(1));
        assertEquals(SchemaMigrations.SCRIPT_V1_0, scripts.get(0));
        assertEquals(SchemaMigrations.SCRIPT_V2_0, scripts.get(1));
        assertTrue(SchemaMigrations.SCRIPT_V1_0.compareTo(SchemaMigrations.SCRIPT_V2_0) < 0,
                "les scripts doivent s'executer dans l'ordre alphabetique des versions");
    }

    @Test
    @DisplayName("L'executeur expose l'URL JDBC sur laquelle il travaille")
    void executeur_exposeSonUrlJdbc() {
        MigrationExecutor executeur = executeur();

        assertNotNull(executeur.getJdbcUrl());
        assertTrue(executeur.getJdbcUrl().startsWith("jdbc:h2:mem:"),
                "URL inattendue : " + executeur.getJdbcUrl());
        assertTrue(executeur.toString().contains("jdbc:h2:mem:"),
                "toString doit rappeler la cible : " + executeur);
    }

    @Test
    @DisplayName("Le schema migre contient bien les 5 tables metier")
    void schemaMigre_contientLesTablesMetier() {
        MigrationExecutor executeur = executeur();

        assertTrue(executeur.tableExiste("utilisateurs"));
        assertTrue(executeur.tableExiste("salles"));
        assertTrue(executeur.tableExiste("equipements"));
        assertTrue(executeur.tableExiste("reservations"));
        assertTrue(executeur.tableExiste("salle_equipements"));
        assertFalse(executeur.tableExiste("table_qui_n_existe_pas"));
    }

    // ------------------------------------------------------------------
    // Outils
    // ------------------------------------------------------------------

    /** Compte les lignes d'une table via une connexion JDBC independante. */
    private long compterLignes(MigrationExecutor executeur, String table) {
        try (Connection connexion = executeur.ouvrirConnexion();
                Statement statement = connexion.createStatement();
                ResultSet resultat = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            resultat.next();
            return resultat.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture impossible de la table " + table, e);
        }
    }
}
