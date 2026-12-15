package com.example.test;

import java.util.logging.Level;
import java.util.logging.Logger;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.EntityTransaction;

/**
 * Remise a zero du schema entre deux tests.
 *
 * <p>Les tests partagent une meme base H2 en memoire ({@code DB_CLOSE_DELAY=-1}) et un
 * meme {@code EntityManagerFactory} : sans nettoyage, chaque test verrait les donnees
 * laissees par le precedent et les comptages seraient faux. Deux precautions :</p>
 *
 * <ul>
 *   <li>les tables sont videes dans l'ordre inverse des dependances, sinon les cles
 *       etrangeres bloquent la suppression ;</li>
 *   <li>les compteurs {@code IDENTITY} sont remis a 1 avec
 *       {@code ALTER TABLE ... ALTER COLUMN id RESTART WITH 1}. Un {@code DELETE} ne
 *       reinitialise pas ces compteurs sous H2 : sans cette etape, le deuxieme test qui
 *       cree une salle obtiendrait l'identifiant 7 au lieu de 1.</li>
 * </ul>
 *
 * <p>La table technique {@code schema_version} n'est volontairement jamais touchee :
 * les migrations restent marquees comme appliquees, ce qui permet de verifier
 * l'idempotence de {@code SchemaMigrations.assurerSchema()}.</p>
 */
public final class NettoyageBase {

    private static final Logger LOGGER = Logger.getLogger(NettoyageBase.class.getName());

    /** Tables metier, dans l'ordre de suppression impose par les cles etrangeres. */
    private static final String[] TABLES = {
        "salle_equipements",
        "reservations",
        "equipements",
        "salles",
        "utilisateurs"
    };

    /** Tables dont le compteur d'identite est remis a 1. */
    private static final String[] TABLES_IDENTITE = {
        "reservations",
        "equipements",
        "salles",
        "utilisateurs"
    };

    private NettoyageBase() {
        // classe utilitaire
    }

    /** Vide toutes les tables metier et remet les compteurs d'identite a 1. */
    public static void vider(EntityManagerFactory emf) {
        EntityManager em = emf.createEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            for (String table : TABLES) {
                em.createNativeQuery("DELETE FROM " + table).executeUpdate();
            }
            for (String table : TABLES_IDENTITE) {
                em.createNativeQuery("ALTER TABLE " + table + " ALTER COLUMN id RESTART WITH 1")
                        .executeUpdate();
            }
            tx.commit();
            LOGGER.log(Level.FINE, "Base videe et compteurs d''identite reinitialises");
        } catch (RuntimeException e) {
            if (tx.isActive()) {
                tx.rollback();
            }
            throw e;
        } finally {
            em.close();
        }
    }

    /** Nombre de lignes d'une table, utile pour verifier qu'un nettoyage a bien eu lieu. */
    public static long compter(EntityManagerFactory emf, String table) {
        EntityManager em = emf.createEntityManager();
        try {
            Object resultat = em.createNativeQuery("SELECT COUNT(*) FROM " + table)
                    .getSingleResult();
            return ((Number) resultat).longValue();
        } finally {
            em.close();
        }
    }
}
