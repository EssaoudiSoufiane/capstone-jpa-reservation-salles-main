package com.example.service;

/**
 * Levee lorsqu'un creneau demande depasse la capacite d'accueil de la salle,
 * ou lorsque la salle ou l'utilisateur reference n'existe pas.
 */
public class CapaciteDepasseeException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public CapaciteDepasseeException(String message) {
        super(message);
    }
}
