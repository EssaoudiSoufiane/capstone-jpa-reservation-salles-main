package com.example.test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.Utilisateur;
import com.example.service.ReservationService;
import com.example.util.JpaUtil;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.EntityTransaction;

/**
 * Base commune a tous les tests d'integration.
 *
 * <p>Trois responsabilites :</p>
 *
 * <ol>
 *   <li><strong>Cycle de vie de l'EntityManagerFactory</strong> — ouvert une fois pour
 *       la classe de test ({@code @BeforeAll}), ferme a la fin ({@code @AfterAll}).</li>
 *   <li><strong>Robustesse au desordre des classes</strong> — {@code preparer()} relit
 *       {@code JpaUtil.getEntityManagerFactory()} a chaque test. C'est indispensable :
 *       {@code MainApp.main} ferme l'unite de persistance en sortant, et rien ne garantit
 *       l'ordre d'execution des classes. Sans cette relecture, les tests qui suivent
 *       travailleraient sur un {@code EntityManagerFactory} mort.</li>
 *   <li><strong>Isolation</strong> — le cache de second niveau est vide puis les tables
 *       sont tronquees avant chaque test ({@link NettoyageBase}). Vider le cache est
 *       necessaire parce qu'une suppression faite en SQL natif ne le notifie pas :
 *       l'entite supprimee resterait servie par le cache.</li>
 * </ol>
 */
public abstract class AbstractJpaTest {

    private static final Logger LOGGER = Logger.getLogger(AbstractJpaTest.class.getName());

    protected static EntityManagerFactory emf;

    /** EntityManager du test courant, ouvert par {@code preparer()}. */
    protected EntityManager em;

    /** Service construit sur {@link #em} : la plupart des tests passent par lui. */
    protected ReservationService service;

    @BeforeAll
    static void ouvrirEntityManagerFactory() {
        emf = JpaUtil.getEntityManagerFactory();
    }

    @AfterAll
    static void fermerEntityManagerFactory() {
        JpaUtil.close();
    }

    @BeforeEach
    void preparer() {
        emf = JpaUtil.getEntityManagerFactory();
        JpaUtil.evictSecondLevelCache();
        NettoyageBase.vider(emf);
        em = emf.createEntityManager();
        service = new ReservationService(em);
    }

    @AfterEach
    void liberer() {
        if (em != null) {
            try {
                if (em.isOpen()) {
                    em.close();
                }
            } catch (RuntimeException e) {
                // MainAppTest a pu fermer l'unite de persistance sous nos pieds.
                LOGGER.log(Level.FINE, "EntityManager deja invalide : " + e.getMessage());
            }
            em = null;
        }
        service = null;
    }

    // ------------------------------------------------------------------
    // Aides
    // ------------------------------------------------------------------

    /**
     * Execute un travail dans une transaction en respectant le proprietaire :
     * si l'appelant a deja ouvert une transaction, on la rejoint au lieu d'en demarrer
     * une seconde (Hibernate interdit deux transactions concurrentes sur un meme
     * EntityManager).
     */
    protected void dansUneTransaction(Runnable travail) {
        EntityTransaction tx = em.getTransaction();
        boolean proprietaire = !tx.isActive();
        if (proprietaire) {
            tx.begin();
        }
        try {
            travail.run();
            if (proprietaire) {
                tx.commit();
            } else {
                em.flush();
            }
        } catch (RuntimeException e) {
            if (proprietaire && tx.isActive()) {
                tx.rollback();
            }
            throw e;
        }
    }

    /** Peuple la base avec le jeu de donnees de reference (13 reservations). */
    protected void initialiserDonnees() {
        new com.example.util.DataInitializer(em).initData();
    }

    /** Une salle du jeu de donnees, rechargee par son nom. */
    protected Salle salleParNom(String nom) {
        return em.createQuery("SELECT s FROM Salle s WHERE s.nom = :nom", Salle.class)
                .setParameter("nom", nom)
                .getSingleResult();
    }

    /** Un utilisateur du jeu de donnees, recharge par son email. */
    protected Utilisateur utilisateurParEmail(String email) {
        return em.createQuery("SELECT u FROM Utilisateur u WHERE u.email = :email", Utilisateur.class)
                .setParameter("email", email)
                .getSingleResult();
    }

    /** Toutes les reservations, triees par date de debut. */
    protected List<Reservation> toutesLesReservations() {
        return em.createQuery("SELECT r FROM Reservation r ORDER BY r.dateDebut", Reservation.class)
                .getResultList();
    }

    /** Demain a 9 h : ancre temporelle stable, comme dans le jeu de donnees. */
    protected static LocalDateTime demain9h() {
        return LocalDate.now().plusDays(1).atTime(9, 0);
    }

    /** Un creneau tres eloigne, garanti libre de toute reservation du jeu de donnees. */
    protected static LocalDateTime creneauLibre() {
        return LocalDate.now().plusYears(1).atTime(10, 0);
    }
}
