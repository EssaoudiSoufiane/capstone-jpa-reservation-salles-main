package com.example.util;

import java.util.Locale;
import java.util.logging.Logger;

import javax.persistence.EntityManager;

import org.hibernate.Session;
import org.hibernate.stat.QueryStatistics;
import org.hibernate.stat.Statistics;

/**
 * Restitue les statistiques Hibernate collectees par le {@code SessionFactory}.
 *
 * <p>Les compteurs ne sont alimentes que si {@code hibernate.generate_statistics=true}
 * figure dans la persistence-unit ; sans cette propriete, toutes les valeurs restent a
 * zero et le rapport est trompeur. La mesure est faite via
 * {@code em.unwrap(Session.class).getSessionFactory().getStatistics()} : les
 * statistiques appartiennent au {@code SessionFactory}, pas a l'{@code EntityManager}.</p>
 *
 * <p>Le rapport porte sur le cycle de vie complet du {@code SessionFactory}. Pour
 * mesurer une seule operation, appeler {@link JpaUtil#resetStatistics()} juste avant.</p>
 */
public class PerformanceReport {

    private static final Logger LOGGER = Logger.getLogger(PerformanceReport.class.getName());

    private static final String BANNIERE = "=== RAPPORT DE PERFORMANCE ===";

    private final EntityManager em;

    public PerformanceReport(EntityManager em) {
        this.em = em;
    }

    /** Imprime le rapport sur la sortie standard. */
    public void printReport() {
        Mesures mesures = mesurer();
        StringBuilder rapport = new StringBuilder();
        rapport.append(System.lineSeparator()).append(BANNIERE).append(System.lineSeparator());
        rapport.append(mesures.format());
        rapport.append("================================");
        System.out.println(rapport);
    }

    /** Retourne les compteurs sans rien imprimer (utilise par les tests). */
    public Mesures mesurer() {
        Statistics stats = em.unwrap(Session.class).getSessionFactory().getStatistics();
        return new Mesures(stats);
    }

    /** Instantane immuable des compteurs Hibernate. */
    public static final class Mesures {

        private final long requetesExecutees;
        private final long cacheL2Succes;
        private final long cacheL2Echecs;
        private final long cacheL2Ecritures;
        private final long transactions;
        private final long tempsTotalRequetesMs;
        private final long tempsMaxRequeteMs;
        private final long instructionsPreparees;
        private final long entitesChargees;
        private final long entitesInserees;
        private final long entitesMisesAJour;
        private final long collectionsChargees;
        private final long cacheRequetesSucces;
        private final long cacheRequetesEchecs;

        Mesures(Statistics stats) {
            this.requetesExecutees = stats.getQueryExecutionCount();
            this.cacheL2Succes = stats.getSecondLevelCacheHitCount();
            this.cacheL2Echecs = stats.getSecondLevelCacheMissCount();
            this.cacheL2Ecritures = stats.getSecondLevelCachePutCount();
            this.transactions = stats.getTransactionCount();
            this.tempsTotalRequetesMs = tempsTotalRequetes(stats);
            this.tempsMaxRequeteMs = stats.getQueryExecutionMaxTime();
            this.instructionsPreparees = stats.getPrepareStatementCount();
            this.entitesChargees = stats.getEntityLoadCount();
            this.entitesInserees = stats.getEntityInsertCount();
            this.entitesMisesAJour = stats.getEntityUpdateCount();
            this.collectionsChargees = stats.getCollectionLoadCount();
            this.cacheRequetesSucces = stats.getQueryCacheHitCount();
            this.cacheRequetesEchecs = stats.getQueryCacheMissCount();
        }

        /**
         * Temps cumule de toutes les requetes HQL/JPQL, en millisecondes.
         *
         * <p>L'interface {@code Statistics} de Hibernate 5 n'expose pas de total : elle
         * ne fournit que le temps de la requete la plus lente
         * ({@code getQueryExecutionMaxTime}) et, requete par requete, son temps cumule
         * via {@code getQueryStatistics(hql).getExecutionTotalTime()}. Le total est donc
         * reconstruit en parcourant les requetes enregistrees.</p>
         */
        private static long tempsTotalRequetes(Statistics stats) {
            long total = 0L;
            String[] requetes = stats.getQueries();
            if (requetes == null) {
                return 0L;
            }
            for (String hql : requetes) {
                QueryStatistics qs = stats.getQueryStatistics(hql);
                if (qs != null) {
                    total += qs.getExecutionTotalTime();
                }
            }
            return total;
        }

        /**
         * Taux d'efficacite du cache de second niveau, entre 0 et 1.
         * Vaut 0 tant qu'aucune recherche n'a eu lieu.
         */
        public double tauxSuccesCacheL2() {
            long total = cacheL2Succes + cacheL2Echecs;
            return total == 0 ? 0.0 : (double) cacheL2Succes / total;
        }

        public String format() {
            StringBuilder sb = new StringBuilder();
            ligne(sb, "Requetes executees", requetesExecutees);
            ligne(sb, "Cache L2 - succes", cacheL2Succes);
            ligne(sb, "Cache L2 - echecs", cacheL2Echecs);
            ligne(sb, "Cache L2 - ecritures", cacheL2Ecritures);
            ligne(sb, "Transactions", transactions);
            ligne(sb, "Temps total des requetes (ms)", tempsTotalRequetesMs);
            ligne(sb, "Requete la plus lente (ms)", tempsMaxRequeteMs);
            sb.append(System.lineSeparator());
            ligne(sb, "Taux de succes du cache L2",
                    String.format(Locale.ROOT, "%.1f %%", tauxSuccesCacheL2() * 100.0));
            ligne(sb, "Instructions JDBC preparees", instructionsPreparees);
            ligne(sb, "Entites chargees", entitesChargees);
            ligne(sb, "Entites inserees", entitesInserees);
            ligne(sb, "Entites mises a jour", entitesMisesAJour);
            ligne(sb, "Collections chargees", collectionsChargees);
            ligne(sb, "Cache de requetes - succes", cacheRequetesSucces);
            ligne(sb, "Cache de requetes - echecs", cacheRequetesEchecs);
            return sb.toString();
        }

        private static void ligne(StringBuilder sb, String libelle, long valeur) {
            sb.append(String.format("%-36s : %d%n", libelle, valeur));
        }

        private static void ligne(StringBuilder sb, String libelle, String valeur) {
            sb.append(String.format("%-36s : %s%n", libelle, valeur));
        }

        public long getRequetesExecutees() {
            return requetesExecutees;
        }

        public long getCacheL2Succes() {
            return cacheL2Succes;
        }

        public long getCacheL2Echecs() {
            return cacheL2Echecs;
        }

        public long getCacheL2Ecritures() {
            return cacheL2Ecritures;
        }

        public long getTransactions() {
            return transactions;
        }

        public long getTempsTotalRequetesMs() {
            return tempsTotalRequetesMs;
        }

        public long getTempsMaxRequeteMs() {
            return tempsMaxRequeteMs;
        }

        public long getInstructionsPreparees() {
            return instructionsPreparees;
        }

        public long getEntitesChargees() {
            return entitesChargees;
        }

        public long getEntitesInserees() {
            return entitesInserees;
        }

        public long getEntitesMisesAJour() {
            return entitesMisesAJour;
        }

        public long getCollectionsChargees() {
            return collectionsChargees;
        }

        public long getCacheRequetesSucces() {
            return cacheRequetesSucces;
        }

        public long getCacheRequetesEchecs() {
            return cacheRequetesEchecs;
        }

        @Override
        public String toString() {
            return "Mesures{requetes=" + requetesExecutees
                    + ", cacheL2Succes=" + cacheL2Succes
                    + ", cacheL2Echecs=" + cacheL2Echecs
                    + ", cacheL2Ecritures=" + cacheL2Ecritures
                    + ", transactions=" + transactions
                    + ", tempsRequetesMs=" + tempsTotalRequetesMs + "}";
        }
    }
}
