package com.example.model;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

import javax.persistence.Cacheable;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.ManyToMany;
import javax.persistence.Table;

import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

/**
 * Equipement pouvant etre installe dans une ou plusieurs salles
 * (projecteur, tableau blanc, visioconference...).
 *
 * <p>Entite de reference : elle est peu modifiee et beaucoup lue, c'est donc un
 * excellent candidat au cache de second niveau (strategie {@code READ_WRITE}).</p>
 */
@Entity
@Table(name = "equipements")
@Cacheable
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class Equipement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nom", nullable = false, unique = true, length = 100)
    private String nom;

    @Column(name = "categorie", nullable = false, length = 50)
    private String categorie;

    @ManyToMany(mappedBy = "equipements", fetch = FetchType.LAZY)
    private Set<Salle> salles = new LinkedHashSet<>();

    protected Equipement() {
        // requis par JPA
    }

    public Equipement(String nom, String categorie) {
        this.nom = nom;
        this.categorie = categorie;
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

    public String getCategorie() {
        return categorie;
    }

    public void setCategorie(String categorie) {
        this.categorie = categorie;
    }

    public Set<Salle> getSalles() {
        return salles;
    }

    @Override
    public boolean equals(Object autre) {
        if (this == autre) {
            return true;
        }
        if (!(autre instanceof Equipement)) {
            return false;
        }
        Equipement autreEquipement = (Equipement) autre;
        return nom != null && nom.equals(autreEquipement.nom);
    }

    @Override
    public int hashCode() {
        return Objects.hash(nom);
    }

    @Override
    public String toString() {
        return "Equipement{nom='" + nom + "', categorie='" + categorie + "'}";
    }
}
