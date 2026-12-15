package com.example.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Acces aux parametres de connexion JDBC.
 *
 * <p>Le TP fournit ces parametres en dur pour MySQL. Ici ils sont externalises dans
 * {@code db.properties} (classpath) afin que la meme application tourne sans
 * installation prealable sur une base H2 en memoire, tout en restant pointable vers
 * un MySQL/PostgreSQL reel par simple edition du fichier.</p>
 */
public final class DbConfig {

    private static final Logger LOGGER = Logger.getLogger(DbConfig.class.getName());

    /** Emplacement classpath du fichier de configuration. */
    public static final String FICHIER_PROPRIETES = "db.properties";

    private static final String CLE_URL = "db.url";
    private static final String CLE_UTILISATEUR = "db.user";
    private static final String CLE_MOT_DE_PASSE = "db.password";
    private static final String CLE_DRIVER = "db.driver";

    /** Valeurs de repli si la cle est absente du fichier. */
    private static final String URL_PAR_DEFAUT = "jdbc:h2:mem:reservation;DB_CLOSE_DELAY=-1";
    private static final String UTILISATEUR_PAR_DEFAUT = "sa";
    private static final String MOT_DE_PASSE_PAR_DEFAUT = "";
    private static final String DRIVER_PAR_DEFAUT = "org.h2.Driver";

    private final String url;
    private final String utilisateur;
    private final String motDePasse;
    private final String driver;

    private DbConfig(String url, String utilisateur, String motDePasse, String driver) {
        this.url = url;
        this.utilisateur = utilisateur;
        this.motDePasse = motDePasse;
        this.driver = driver;
    }

    /** Charge la configuration depuis le classpath, avec repli sur H2 en memoire. */
    public static DbConfig charger() {
        Properties proprietes = new Properties();
        try (InputStream flux = DbConfig.class.getClassLoader()
                .getResourceAsStream(FICHIER_PROPRIETES)) {
            if (flux != null) {
                proprietes.load(flux);
            } else {
                LOGGER.log(Level.WARNING,
                        "{0} absent du classpath : utilisation de la configuration H2 par defaut",
                        FICHIER_PROPRIETES);
            }
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Lecture de " + FICHIER_PROPRIETES
                    + " impossible : configuration H2 par defaut utilisee", e);
        }
        return new DbConfig(
                proprietes.getProperty(CLE_URL, URL_PAR_DEFAUT).trim(),
                proprietes.getProperty(CLE_UTILISATEUR, UTILISATEUR_PAR_DEFAUT).trim(),
                proprietes.getProperty(CLE_MOT_DE_PASSE, MOT_DE_PASSE_PAR_DEFAUT).trim(),
                proprietes.getProperty(CLE_DRIVER, DRIVER_PAR_DEFAUT).trim());
    }

    /** Charge le driver JDBC declare, en ignorant silencieusement son absence. */
    public void chargerDriver() {
        try {
            Class.forName(driver);
        } catch (ClassNotFoundException e) {
            LOGGER.log(Level.FINE, "Driver JDBC {0} introuvable, chargement automatique",
                    driver);
        }
    }

    public String getUrl() {
        return url;
    }

    public String getUtilisateur() {
        return utilisateur;
    }

    public String getMotDePasse() {
        return motDePasse;
    }

    public String getDriver() {
        return driver;
    }

    @Override
    public String toString() {
        return "DbConfig{url='" + url + "', utilisateur='" + utilisateur + "'}";
    }
}
