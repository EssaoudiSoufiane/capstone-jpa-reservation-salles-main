package com.example.model;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import javax.persistence.Cacheable;
import javax.persistence.CascadeType;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.JoinTable;
import javax.persistence.ManyToMany;
import javax.persistence.OneToMany;
import javax.persistence.Table;

import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/**
 * Salle reservable.
 *
 * <p>La colonne {@code description} est volontairement <em>absente</em> du script de
 * creation initial ({@code v1_0__schema_initial.sql}) : elle n'est ajoutee que par la
 * migration {@code v2_0__add_description_and_index.sql}, ce qui permet de demontrer une
 * vraie evolution de schema. Le mode {@code hbm2ddl.auto=validate} echoue tant que la
 * migration n'a pas ete jouee.</p>
 */
@Entity
@Table(name = "salles")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class Salle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nom", nullable = false, unique = true, length = 100)
    private String nom;

    @Column(name = "capacite", nullable = false)
    private int capacite;

    @Column(name = "batiment", nullable = false, length = 50)
    private String batiment;

    /** Ajoutee par la migration {@code v2_0}. */
    @Column(name = "description", length = 255)
    private String description;

    @ManyToMany(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
            name = "salle_equipements",
            joinColumns = @JoinColumn(name = "salle_id"),
            inverseJoinColumns = @JoinColumn(name = "equipement_id"))
    private Set<Equipement> equipements = new LinkedHashSet<>();

    @OneToMany(mappedBy = "salle", fetch = FetchType.LAZY)
    private Set<Reservation> reservations = new LinkedHashSet<>();

    protected Salle() {
        // requis par JPA
    }

    public Salle(String nom, int capacite, String batiment) {
        this.nom = nom;
        this.capacite = capacite;
        this.batiment = batiment;
    }

    /** Ajoute un equipement en maintenant les deux cotes de l'association. */
    public void ajouterEquipement(Equipement equipement) {
        equipements.add(equipement);
        equipement.getSalles().add(this);
    }

    public void retirerEquipement(Equipement equipement) {
        equipements.remove(equipement);
        equipement.getSalles().remove(this);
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

    public int getCapacite() {
        return capacite;
    }

    public void setCapacite(int capacite) {
        this.capacite = capacite;
    }

    public String getBatiment() {
        return batiment;
    }

    public void setBatiment(String batiment) {
        this.batiment = batiment;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Set<Equipement> getEquipements() {
        return equipements;
    }

    public Set<Reservation> getReservations() {
        return reservations;
    }

    @Override
    public boolean equals(Object autre) {
        if (this == autre) {
            return true;
        }
        if (!(autre instanceof Salle)) {
            return false;
        }
        Salle autreSalle = (Salle) autre;
        return nom != null && nom.equals(autreSalle.nom);
    }

    @Override
    public int hashCode() {
        return Objects.hash(nom);
    }

    @Override
    public String toString() {
        return "Salle{id=" + id + ", nom='" + nom + "', capacite=" + capacite
                + ", batiment='" + batiment + "'}";
    }
}
