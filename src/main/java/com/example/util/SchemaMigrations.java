package com.example.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Catalogue ordonne des migrations de schema et point d'entree unique pour les jouer.
 *
 * <p>Centraliser la liste evite la situation ou {@code MainApp} joue une migration et
 * les tests une autre : une seule source de verite pour l'etat attendu du schema.</p>
 *
 * <p>L'ordre est significatif : {@code v1_0} cree les tables, {@code v2_0} ajoute la
 * colonne {@code description} et l'index unique sur l'email. Inverser les deux ferait
 * echouer la seconde sur une table inexistante.</p>
 */
public final class SchemaMigrations {

    private static final Logger LOGGER = Logger.getLogger(SchemaMigrations.class.getName());

    public static final String VERSION_V1_0 = "1.0";
    public static final String VERSION_V2_0 = "2.0";

    public static final String SCRIPT_V1_0 = "db/migration/v1_0__schema_initial.sql";
    public static final String SCRIPT_V2_0 = "db/migration/v2_0__add_description_and_index.sql";

    /** Couples (version, script) dans l'ordre d'application. */
    private static final String[][] MIGRATIONS = {
        {VERSION_V1_0, SCRIPT_V1_0},
        {VERSION_V2_0, SCRIPT_V2_0},
    };

    private SchemaMigrations() {
    }

    /** Liste des versions connues, dans l'ordre. */
    public static List<String> versions() {
        List<String> versions = new ArrayList<>(MIGRATIONS.length);
        for (String[] migration : MIGRATIONS) {
            versions.add(migration[0]);
        }
        return Collections.unmodifiableList(versions);
    }

    /** Liste des scripts connus, dans l'ordre. */
    public static List<String> scripts() {
        List<String> scripts = new ArrayList<>(MIGRATIONS.length);
        for (String[] migration : MIGRATIONS) {
            scripts.add(migration[1]);
        }
        return Collections.unmodifiableList(scripts);
    }

    /**
     * Joue les migrations non encore appliquees, avec la configuration de
     * {@code db.properties}.
     *
     * <p>Doit etre appele AVANT {@link JpaUtil#getEntityManagerFactory()} : Hibernate
     * est configure en {@code hbm2ddl.auto=validate} et refuse de demarrer si le
     * schema ne correspond pas au mapping.</p>
     *
     * @return la liste des versions effectivement appliquees lors de cet appel
     */
    public static List<String> assurerSchema() {
        return assurerSchema(MigrationExecutor.depuisConfiguration(DbConfig.charger()));
    }

    /** Variante avec un executeur deja construit (tests sur une base dediee). */
    public static List<String> assurerSchema(MigrationExecutor executor) {
        List<String> appliquees = new ArrayList<>();
        for (String[] migration : MIGRATIONS) {
            try {
                if (executor.appliquerSiNecessaire(migration[0], migration[1])) {
                    appliquees.add(migration[0]);
                }
            } catch (RuntimeException e) {
                LOGGER.log(Level.SEVERE, "Migration " + migration[0] + " en echec", e);
                throw e;
            }
        }
        if (appliquees.isEmpty()) {
            LOGGER.log(Level.INFO, "Schema deja a jour (versions {0})", versions());
        } else {
            LOGGER.log(Level.INFO, "Schema mis a jour : versions {0}", appliquees);
        }
        return appliquees;
    }
}
