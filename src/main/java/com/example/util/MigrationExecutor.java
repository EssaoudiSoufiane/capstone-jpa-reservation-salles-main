package com.example.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Execute des scripts SQL de migration lus depuis le classpath, en JDBC pur.
 *
 * <p>L'application ne demarre pas Hibernate avant que les migrations aient ete
 * jouees : le schema est cree par le SQL, puis {@code hbm2ddl.auto=validate} verifie
 * que le mapping JPA correspond bien au resultat. Une migration oubliee fait donc
 * echouer le demarrage au lieu de produire une erreur au premier acces aux donnees.</p>
 *
 * <p>Le sujet du capstone execute le fichier entier en un seul
 * {@code stmt.execute(sql.toString())}. C'est insuffisant des qu'un script contient
 * deux instructions, ce qui est le cas de la migration v2.0 : le fichier est donc
 * decoupe sur le point-virgule et chaque instruction est jouee separement, apres
 * suppression des commentaires {@code --} et {@code /* ... *}{@code /}.</p>
 *
 * <p>Le suivi de version s'appuie sur une table {@code schema_version} : une migration
 * deja appliquee n'est pas rejouee, ce qui rend le demarrage idempotent (relancer
 * l'application ne provoque pas de "table already exists").</p>
 */
public class MigrationExecutor {

    private static final Logger LOGGER = Logger.getLogger(MigrationExecutor.class.getName());

    /** Table de suivi des migrations appliquees. */
    public static final String TABLE_VERSION = "schema_version";

    private final String jdbcUrl;
    private final String username;
    private final String password;

    public MigrationExecutor(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
    }

    /** Construit un executeur a partir de la configuration de l'application. */
    public static MigrationExecutor depuisConfiguration(DbConfig config) {
        config.chargerDriver();
        return new MigrationExecutor(config.getUrl(), config.getUtilisateur(), config.getMotDePasse());
    }

    /** Ouvre une connexion JDBC autonome (le pool Hibernate n'existe pas encore). */
    public Connection ouvrirConnexion() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    // ------------------------------------------------------------------
    // API du sujet
    // ------------------------------------------------------------------

    /**
     * Joue toutes les instructions d'un script SQL du classpath.
     *
     * @param scriptPath chemin classpath, par exemple
     *                   {@code "db/migration/v2_0__add_description_and_index.sql"}
     * @return la liste des instructions reellement executees
     */
    public List<String> executeMigration(String scriptPath) {
        List<String> instructions = lireInstructions(scriptPath);
        if (instructions.isEmpty()) {
            LOGGER.log(Level.WARNING, "Script {0} : aucune instruction a executer", scriptPath);
            return Collections.emptyList();
        }

        try (Connection connexion = ouvrirConnexion()) {
            boolean autoCommitInitial = connexion.getAutoCommit();
            connexion.setAutoCommit(false);
            try (Statement stmt = connexion.createStatement()) {
                for (String sql : instructions) {
                    stmt.execute(sql);
                }
                connexion.commit();
            } catch (SQLException e) {
                connexion.rollback();
                LOGGER.log(Level.SEVERE,
                        "Echec de la migration " + scriptPath + " : " + e.getMessage(), e);
                throw new IllegalStateException(
                        "Migration " + scriptPath + " interrompue, transaction annulee", e);
            } finally {
                connexion.setAutoCommit(autoCommitInitial);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "Connexion JDBC impossible sur " + jdbcUrl, e);
            throw new IllegalStateException("Migration " + scriptPath + " impossible", e);
        }

        LOGGER.log(Level.INFO, "Migration {0} appliquee ({1} instruction(s))",
                new Object[]{scriptPath, instructions.size()});
        return instructions;
    }

    // ------------------------------------------------------------------
    // Lecture et decoupage du script
    // ------------------------------------------------------------------

    /**
     * Lit le script depuis le classpath et le decoupe en instructions.
     * Visible pour les tests : c'est la partie la plus fragile de l'executeur.
     */
    public List<String> lireInstructions(String scriptPath) {
        String contenu = lireRessource(scriptPath);
        return decouperInstructions(contenu);
    }

    private String lireRessource(String scriptPath) {
        try (InputStream flux = getClass().getClassLoader().getResourceAsStream(scriptPath)) {
            if (flux == null) {
                throw new IllegalArgumentException(
                        "Script de migration introuvable dans le classpath : " + scriptPath);
            }
            StringBuilder contenu = new StringBuilder();
            try (BufferedReader lecteur = new BufferedReader(
                    new InputStreamReader(flux, StandardCharsets.UTF_8))) {
                String ligne;
                while ((ligne = lecteur.readLine()) != null) {
                    contenu.append(ligne).append('\n');
                }
            }
            return contenu.toString();
        } catch (IOException e) {
            throw new IllegalStateException("Lecture impossible du script " + scriptPath, e);
        }
    }

    /**
     * Decoupe un script en instructions terminees par un point-virgule.
     *
     * <p>Les commentaires sont retires AVANT l'assemblage : un {@code --} conserve au
     * milieu d'une instruction assemblee commenterait tout ce qui suit, puisque les
     * sauts de ligne disparaissent.</p>
     */
    public static List<String> decouperInstructions(String script) {
        List<String> instructions = new ArrayList<>();
        StringBuilder courante = new StringBuilder();
        boolean dansCommentaireBloc = false;

        for (String ligneBrute : script.split("\\R")) {
            String ligne = ligneBrute;

            if (dansCommentaireBloc) {
                int fin = ligne.indexOf("*/");
                if (fin < 0) {
                    continue;
                }
                ligne = ligne.substring(fin + 2);
                dansCommentaireBloc = false;
            }

            int debutBloc = ligne.indexOf("/*");
            while (debutBloc >= 0) {
                int finBloc = ligne.indexOf("*/", debutBloc + 2);
                if (finBloc < 0) {
                    ligne = ligne.substring(0, debutBloc);
                    dansCommentaireBloc = true;
                    break;
                }
                ligne = ligne.substring(0, debutBloc) + " " + ligne.substring(finBloc + 2);
                debutBloc = ligne.indexOf("/*");
            }

            int commentaireLigne = ligne.indexOf("--");
            if (commentaireLigne >= 0) {
                ligne = ligne.substring(0, commentaireLigne);
            }

            if (ligne.trim().isEmpty()) {
                continue;
            }
            courante.append(ligne).append('\n');

            // Un script peut porter plusieurs instructions sur la meme ligne.
            int pointVirgule;
            while ((pointVirgule = courante.indexOf(";")) >= 0) {
                String instruction = courante.substring(0, pointVirgule).trim();
                courante.delete(0, pointVirgule + 1);
                if (!instruction.isEmpty()) {
                    instructions.add(instruction);
                }
            }
        }

        String reste = courante.toString().trim();
        if (!reste.isEmpty()) {
            // Instruction finale sans point-virgule : toleree.
            instructions.add(reste);
        }
        return instructions;
    }

    // ------------------------------------------------------------------
    // Introspection et suivi de version
    // ------------------------------------------------------------------

    /** Vrai si une table (ou vue) du nom donne existe dans le schema courant. */
    public boolean tableExiste(String nomTable) {
        try (Connection connexion = ouvrirConnexion()) {
            return tableExiste(connexion, nomTable);
        } catch (SQLException e) {
            throw new IllegalStateException("Introspection du schema impossible", e);
        }
    }

    private boolean tableExiste(Connection connexion, String nomTable) throws SQLException {
        DatabaseMetaData metaDonnees = connexion.getMetaData();
        String motif = nomTable.toUpperCase(java.util.Locale.ROOT);
        try (ResultSet tables = metaDonnees.getTables(null, null, motif, new String[]{"TABLE"})) {
            return tables.next();
        }
    }

    /** Cree la table de suivi si elle n'existe pas encore. */
    public void creerTableVersion() {
        try (Connection connexion = ouvrirConnexion()) {
            if (tableExiste(connexion, TABLE_VERSION)) {
                return;
            }
            try (Statement stmt = connexion.createStatement()) {
                stmt.execute("CREATE TABLE " + TABLE_VERSION + " ("
                        + "version VARCHAR(50) NOT NULL PRIMARY KEY, "
                        + "appliquee_le TIMESTAMP NOT NULL)");
            }
            LOGGER.log(Level.INFO, "Table de suivi {0} creee", TABLE_VERSION);
        } catch (SQLException e) {
            throw new IllegalStateException("Creation de " + TABLE_VERSION + " impossible", e);
        }
    }

    /** Vrai si la version donnee a deja ete enregistree comme appliquee. */
    public boolean migrationAppliquee(String version) {
        if (!tableExiste(TABLE_VERSION)) {
            return false;
        }
        String sql = "SELECT COUNT(*) FROM " + TABLE_VERSION + " WHERE version = ?";
        try (Connection connexion = ouvrirConnexion();
             PreparedStatement ps = connexion.prepareStatement(sql)) {
            ps.setString(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lecture de " + TABLE_VERSION + " impossible", e);
        }
    }

    /** Enregistre une version comme appliquee. */
    public void marquerAppliquee(String version) {
        creerTableVersion();
        String sql = "INSERT INTO " + TABLE_VERSION + " (version, appliquee_le) VALUES (?, ?)";
        try (Connection connexion = ouvrirConnexion();
             PreparedStatement ps = connexion.prepareStatement(sql)) {
            ps.setString(1, version);
            ps.setTimestamp(2, new java.sql.Timestamp(System.currentTimeMillis()));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Enregistrement de la version " + version + " impossible", e);
        }
    }

    /**
     * Joue le script si sa version n'a pas encore ete appliquee, puis l'enregistre.
     *
     * @return {@code true} si le script a effectivement ete joue
     */
    public boolean appliquerSiNecessaire(String version, String scriptPath) {
        creerTableVersion();
        if (migrationAppliquee(version)) {
            LOGGER.log(Level.INFO, "Migration {0} deja appliquee, ignoree", version);
            return false;
        }
        executeMigration(scriptPath);
        marquerAppliquee(version);
        return true;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    @Override
    public String toString() {
        return "MigrationExecutor{url='" + jdbcUrl + "'}";
    }
}
