package com.example.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.persistence.Cacheable;
import javax.persistence.CascadeType;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.OneToMany;
import javax.persistence.Table;
import javax.persistence.Version;

import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/**
 * Utilisateur de l'application de reservation de salles.
 *
 * <p>Deux points structurants :</p>
 * <ul>
 *   <li>{@code @Version} active le verrouillage optimiste : toute mise a jour
 *       concurrente d'un meme utilisateur leve une {@code OptimisticLockException}
 *       au lieu d'ecraser silencieusement la modification de l'autre transaction ;</li>
 *   <li>{@code @Cacheable} + {@code @Cache(READ_WRITE)} placent les instances dans le
 *       cache de second niveau, partage entre tous les {@code EntityManager}.</li>
 * </ul>
 */
@Entity
@Table(name = "utilisateurs")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class Utilisateur {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nom", nullable = false, length = 100)
    private String nom;

    @Column(name = "email", nullable = false, unique = true, length = 150)
    private String email;

    @Column(name = "telephone", length = 20)
    private String telephone;

    /** Compteur de version gere par Hibernate (verrouillage optimiste). */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @OneToMany(mappedBy = "utilisateur", fetch = FetchType.LAZY,
            cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Reservation> reservations = new ArrayList<>();

    protected Utilisateur() {
        // requis par JPA
    }

    public Utilisateur(String nom, String email) {
        this.nom = nom;
        this.email = email;
    }

    public Utilisateur(String nom, String email, String telephone) {
        this(nom, email);
        this.telephone = telephone;
    }

    /**
     * Ajoute une reservation en maintenant les deux cotes de l'association
     * synchronises : oublier le cote proprietaire (la {@code Reservation}) ferait
     * perdre la cle etrangere au moment du flush.
     */
    public void ajouterReservation(Reservation reservation) {
        reservations.add(reservation);
        reservation.setUtilisateur(this);
    }

    public void retirerReservation(Reservation reservation) {
        reservations.remove(reservation);
        reservation.setUtilisateur(null);
    }

    public Long getId() {
        return id;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String telephone) {
        this.telephone = telephone;
    }

    public int getVersion() {
        return version;
    }

    public List<Reservation> getReservations() {
        return reservations;
    }

    @Override
    public boolean equals(Object autre) {
        if (this == autre) {
            return true;
        }
        if (!(autre instanceof Utilisateur)) {
            return false;
        }
        Utilisateur autreUtilisateur = (Utilisateur) autre;
        return email != null && email.equals(autreUtilisateur.email);
    }

    @Override
    public int hashCode() {
        return Objects.hash(email);
    }

    @Override
    public String toString() {
        return "Utilisateur{id=" + id + ", nom='" + nom + "', email='" + email
                + "', version=" + version + "}";
    }
}
