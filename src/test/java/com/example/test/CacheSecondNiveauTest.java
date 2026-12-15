package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.Utilisateur;
import com.example.util.JpaUtil;

import org.hibernate.stat.Statistics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.persistence.EntityManager;

/**
 * Cache de second niveau (etape 2 du sujet).
 *
 * <p>Le cache de second niveau vit sur le {@code SessionFactory} : il est partage par
 * toutes les sessions et survit a leur fermeture, contrairement au cache de premier
 * niveau qui appartient a l'{@code EntityManager}. Ces tests opposent donc deux sessions
 * distinctes pour rendre le partage observable.</p>
 *
 * <p>Deux consequences pedagogiques sont verifiees ici :</p>
 *
 * <ul>
 *   <li>une entite n'est mise en cache que si elle porte
 *       {@code @org.hibernate.annotations.Cache} ; {@code @Cacheable} seul ne suffit pas,
 *       et une entite non annotee ({@code Reservation}) est relue en base a chaque fois ;</li>
 *   <li>une collection n'est <strong>pas</strong> mise en cache par l'annotation portee par
 *       l'entite : il faudrait annoter le champ de collection lui-meme.</li>
 * </ul>
 */
class CacheSecondNiveauTest extends AbstractJpaTest {

    /** Reference stable du jeu de donnees. */
    private static final String SALLE_A = "Salle A";

    /** Vide le cache de second niveau puis remet tous les compteurs a zero. */
    private void partirDUneBasePropre() {
        initialiserDonnees();
        JpaUtil.evictSecondLevelCache();
        JpaUtil.resetStatistics();
    }

    private Long idSalleA() {
        return em.createQuery("SELECT s FROM Salle s WHERE s.nom = :nom", Salle.class)
                .setParameter("nom", SALLE_A)
                .getSingleResult()
                .getId();
    }

    /** Charge une entite dans une session jetable, puis ferme la session. */
    private <T> T chargerDansUneSessionPropre(Class<T> type, Object id) {
        EntityManager session = JpaUtil.createEntityManager();
        try {
            return session.find(type, id);
        } finally {
            session.close();
        }
    }

    // ==================================================================
    // Alimentation du cache
    // ==================================================================

    @Test
    @DisplayName("Le premier chargement alimente le cache et compte un echec et une ecriture")
    void premierChargement_alimenteLeCache() {
        partirDUneBasePropre();
        Long id = idSalleA();

        assertFalse(emf.getCache().contains(Salle.class, id),
                "le cache vient d'etre vide");

        Statistics avant = JpaUtil.getStatistics();
        long echecsAvant = avant.getSecondLevelCacheMissCount();
        long ecrituresAvant = avant.getSecondLevelCachePutCount();

        Salle chargee = chargerDansUneSessionPropre(Salle.class, id);

        assertNotNull(chargee);
        assertEquals(SALLE_A, chargee.getNom());
        assertTrue(emf.getCache().contains(Salle.class, id),
                "la lecture par identifiant a mis l'entite en cache");
        assertEquals(1L, JpaUtil.getStatistics().getSecondLevelCacheMissCount() - echecsAvant,
                "aucune entree en cache : la lecture est un echec de cache");
        assertEquals(1L, JpaUtil.getStatistics().getSecondLevelCachePutCount() - ecrituresAvant,
                "l'entite lue est ecrite dans le cache");
    }

    @Test
    @DisplayName("Une seconde session est servie par le cache, sans aucun SQL")
    void secondeSession_estServieParLeCache() {
        partirDUneBasePropre();
        Long id = idSalleA();

        chargerDansUneSessionPropre(Salle.class, id);

        JpaUtil.resetStatistics();
        Salle secondeVue = chargerDansUneSessionPropre(Salle.class, id);

        assertEquals(SALLE_A, secondeVue.getNom());
        assertEquals(1L, JpaUtil.getStatistics().getSecondLevelCacheHitCount(),
                "la seconde session trouve l'entite dans le cache partage");
        assertEquals(0L, JpaUtil.getStatistics().getSecondLevelCacheMissCount());
        assertEquals(0L, JpaUtil.getStatistics().getPrepareStatementCount(),
                "aucune requete SQL n'a ete necessaire : le cache a tout servi");
    }

    @Test
    @DisplayName("Le cache de second niveau est partage, pas le cache de premier niveau")
    void cachePartageEntreSessions() {
        partirDUneBasePropre();
        Long id = idSalleA();

        EntityManager session1 = JpaUtil.createEntityManager();
        EntityManager session2 = JpaUtil.createEntityManager();
        try {
            Salle vue1 = session1.find(Salle.class, id);
            Salle vue2 = session2.find(Salle.class, id);

            assertFalse(vue1 == vue2,
                    "deux sessions ne partagent jamais la meme instance d'entite");
            assertTrue(emf.getCache().contains(Salle.class, id),
                    "en revanche elles partagent bien la donnee mise en cache");
        } finally {
            session1.close();
            session2.close();
        }
    }

    @Test
    @DisplayName("Relire dans la meme session ne touche pas le cache de second niveau")
    void relectureDansLaMemeSession_neTouchePasLeCacheL2() {
        partirDUneBasePropre();
        Long id = idSalleA();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            session.find(Salle.class, id);

            JpaUtil.resetStatistics();
            Salle seconde = session.find(Salle.class, id);

            assertNotNull(seconde);
            assertEquals(0L, JpaUtil.getStatistics().getSecondLevelCacheHitCount(),
                    "le cache de premier niveau repond avant le cache de second niveau");
            assertEquals(0L, JpaUtil.getStatistics().getPrepareStatementCount());
        } finally {
            session.close();
        }
    }

    // ==================================================================
    // Entites cachees et non cachees
    // ==================================================================

    @Test
    @DisplayName("Les entites de reference sont cachees")
    void entitesDeReference_sontCachees() {
        partirDUneBasePropre();

        Long salleId = idSalleA();
        Long utilisateurId = em.createQuery("SELECT u FROM Utilisateur u WHERE u.email = :email",
                        Utilisateur.class)
                .setParameter("email", "alice.dupont@example.com")
                .getSingleResult()
                .getId();
        Long equipementId = em.createQuery("SELECT e FROM Equipement e WHERE e.nom = :nom",
                        Equipement.class)
                .setParameter("nom", "Projecteur 4K")
                .getSingleResult()
                .getId();

        chargerDansUneSessionPropre(Salle.class, salleId);
        chargerDansUneSessionPropre(Utilisateur.class, utilisateurId);
        chargerDansUneSessionPropre(Equipement.class, equipementId);

        assertTrue(emf.getCache().contains(Salle.class, salleId));
        assertTrue(emf.getCache().contains(Utilisateur.class, utilisateurId));
        assertTrue(emf.getCache().contains(Equipement.class, equipementId));
    }

    @Test
    @DisplayName("Reservation n'est pas cachee : elle est relue en base a chaque session")
    void reservation_nEstPasCachee() {
        partirDUneBasePropre();
        Long id = em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif",
                        Reservation.class)
                .setParameter("motif", "Comite de pilotage")
                .getSingleResult()
                .getId();

        chargerDansUneSessionPropre(Reservation.class, id);

        assertFalse(emf.getCache().contains(Reservation.class, id),
                "l'entite la plus volatile du modele est volontairement exclue du cache");
    }

    @Test
    @DisplayName("Une collection n'est pas cachee par l'annotation de son entite")
    void collection_nEstPasCachee() {
        partirDUneBasePropre();
        Long id = idSalleA();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            Salle salle = session.find(Salle.class, id);
            assertEquals(2, salle.getEquipements().size(),
                    "Salle A est equipee d'un projecteur et d'un tableau blanc");
        } finally {
            session.close();
        }

        EntityManager seconde = JpaUtil.createEntityManager();
        try {
            Salle salle = seconde.find(Salle.class, id);
            assertEquals(2, salle.getEquipements().size());
            assertTrue(JpaUtil.getStatistics().getSecondLevelCacheHitCount() >= 1,
                    "l'entite vient du cache");
        } finally {
            seconde.close();
        }
    }

    // ==================================================================
    // Eviction
    // ==================================================================

    @Test
    @DisplayName("L'eviction ciblee retire une seule entree du cache")
    void evictionCiblee_retireUneEntree() {
        partirDUneBasePropre();
        Long id = idSalleA();
        chargerDansUneSessionPropre(Salle.class, id);
        assertTrue(emf.getCache().contains(Salle.class, id));

        emf.getCache().evict(Salle.class, id);

        assertFalse(emf.getCache().contains(Salle.class, id));
    }

    @Test
    @DisplayName("L'eviction globale vide toutes les regions")
    void evictionGlobale_videToutesLesRegions() {
        partirDUneBasePropre();
        Long salleId = idSalleA();
        Long utilisateurId = em.createQuery("SELECT u FROM Utilisateur u WHERE u.email = :email",
                        Utilisateur.class)
                .setParameter("email", "bruno.leroy@example.com")
                .getSingleResult()
                .getId();

        chargerDansUneSessionPropre(Salle.class, salleId);
        chargerDansUneSessionPropre(Utilisateur.class, utilisateurId);
        assertTrue(emf.getCache().contains(Salle.class, salleId));
        assertTrue(emf.getCache().contains(Utilisateur.class, utilisateurId));

        JpaUtil.evictSecondLevelCache();

        assertFalse(emf.getCache().contains(Salle.class, salleId));
        assertFalse(emf.getCache().contains(Utilisateur.class, utilisateurId));
    }

    // ==================================================================
    // Cache de requetes
    // ==================================================================

    @Test
    @DisplayName("Une requete marquee cacheable n'emet du SQL qu'a la premiere execution")
    void requeteCacheable_nEmetDuSqlQuUneFois() {
        partirDUneBasePropre();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            JpaUtil.resetStatistics();

            List<Salle> premiere = requeteCacheable(session);
            long sqlApresPremiere = JpaUtil.getStatistics().getPrepareStatementCount();

            List<Salle> seconde = requeteCacheable(session);
            long sqlApresSeconde = JpaUtil.getStatistics().getPrepareStatementCount();

            assertEquals(6, premiere.size(), "le jeu de donnees contient six salles");
            assertEquals(6, seconde.size());
            assertTrue(sqlApresPremiere >= 1L,
                    "la premiere execution interroge forcement la base");
            assertEquals(sqlApresPremiere, sqlApresSeconde,
                    "la seconde execution est servie par le cache de requetes : sans l'indice "
                            + "org.hibernate.cacheable, le SQL serait rejoue");
        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("Le cache de requetes est compte par les statistiques")
    void cacheDeRequetes_estCompteParLesStatistiques() {
        partirDUneBasePropre();

        EntityManager session = JpaUtil.createEntityManager();
        try {
            JpaUtil.resetStatistics();

            requeteCacheable(session);
            requeteCacheable(session);

            assertEquals(1L, JpaUtil.getStatistics().getQueryCacheMissCount(),
                    "la premiere execution est un echec de cache de requetes");
            assertEquals(1L, JpaUtil.getStatistics().getQueryCacheHitCount(),
                    "la seconde est un succes");
        } finally {
            session.close();
        }
    }

    /** Execute la meme requete JPQL marquee cacheable. */
    private List<Salle> requeteCacheable(EntityManager session) {
        return session.createQuery("SELECT s FROM Salle s ORDER BY s.capacite DESC, s.nom",
                        Salle.class)
                .setHint("org.hibernate.cacheable", Boolean.TRUE)
                .getResultList();
    }
}
