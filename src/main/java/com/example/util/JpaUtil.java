package com.example.util;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

/**
 * Point d'acces unique a l'{@code EntityManagerFactory}.
 *
 * <p>Un {@code EntityManagerFactory} est concu pour vivre aussi longtemps que
 * l'application : il porte le cache de second niveau, le pool de connexions et les
 * metadonnees. En creer un par appel detruirait le cache et couterait plusieurs
 * centaines de millisecondes a chaque fois.</p>
 */
public final class JpaUtil {

    /** Nom de l'unite de persistance declaree dans {@code META-INF/persistence.xml}. */
    public static final String UNITE_PERSISTANCE = "ReservationPU";

    private static EntityManagerFactory entityManagerFactory;

    private JpaUtil() {
    }

    /**
     * Retourne (en la creant au premier appel) l'unite de persistance partagee.
     *
     * <p>Le schema est mis a jour AVANT la construction de l'EntityManagerFactory : la
     * persistence-unit est en {@code hbm2ddl.auto=validate}, elle refuse donc de
     * demarrer sur un schema incomplet. Centraliser l'appel ici garantit que
     * l'application comme les tests respectent cet ordre, sans avoir a y penser.</p>
     */
    public static synchronized EntityManagerFactory getEntityManagerFactory() {
        if (entityManagerFactory == null || !entityManagerFactory.isOpen()) {
            if (migrationsAutomatiques) {
                SchemaMigrations.assurerSchema();
            }
            entityManagerFactory = Persistence.createEntityManagerFactory(UNITE_PERSISTANCE);
        }
        return entityManagerFactory;
    }

    /**
     * Desactive le declenchement automatique des migrations.
     *
     * <p>Reserve aux tests qui verifient l'echec de la validation du schema : ils
     * veulent construire l'EntityManagerFactory sans que les migrations ne viennent
     * reparer le schema sous leurs pieds.</p>
     */
    public static synchronized void setMigrationsAutomatiques(boolean actives) {
        migrationsAutomatiques = actives;
    }

    private static boolean migrationsAutomatiques = true;

    /** Ouvre un nouvel {@code EntityManager} : c'est lui qui porte le cache de premier niveau. */
    public static EntityManager createEntityManager() {
        return getEntityManagerFactory().createEntityManager();
    }

    /** Ferme l'unite de persistance et libere ses ressources. */
    public static synchronized void close() {
        if (entityManagerFactory != null && entityManagerFactory.isOpen()) {
            entityManagerFactory.close();
        }
        entityManagerFactory = null;
    }

    /** Vrai si l'unite de persistance est ouverte. */
    public static synchronized boolean estOuverte() {
        return entityManagerFactory != null && entityManagerFactory.isOpen();
    }

    /** Statistiques Hibernate (exigent {@code hibernate.generate_statistics=true}). */
    public static Statistics getStatistics() {
        return getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    /**
     * Remet tous les compteurs a zero. Indispensable pour que les mesures soient
     * reproductibles : sans cela, chaque test herite des compteurs des precedents.
     */
    public static void resetStatistics() {
        getStatistics().clear();
    }

    /** Vide le cache de second niveau (toutes regions confondues). */
    public static void evictSecondLevelCache() {
        getEntityManagerFactory().getCache().evictAll();
    }

    /** Ouvre une {@code Session} Hibernate bas niveau (statistiques, cache, verrous). */
    public static Session ouvrirSession(EntityManager em) {
        return em.unwrap(Session.class);
    }
}
