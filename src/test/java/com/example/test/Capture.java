package com.example.test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/**
 * Capture de la sortie standard et de la sortie d'erreur pendant un test.
 *
 * <p>Necessaire pour tester {@code MainApp.main} : le programme ecrit son compte rendu
 * sur {@code System.out} (y compris le SQL, car {@code hibernate.show_sql=true}) et ses
 * avertissements sur {@code System.err}. On remplace les deux flux par des
 * {@code ByteArrayOutputStream} en UTF-8, puis on les restaure a la fermeture.</p>
 *
 * <p>Usage : {@code try (Capture capture = new Capture()) { ...; assertEquals(..., capture.sortie()); }}</p>
 */
public final class Capture implements AutoCloseable {

    private final PrintStream sortieOriginale;
    private final PrintStream erreurOriginale;

    private final ByteArrayOutputStream sortieBrute;
    private final ByteArrayOutputStream erreurBrute;

    public Capture() {
        this.sortieOriginale = System.out;
        this.erreurOriginale = System.err;
        this.sortieBrute = new ByteArrayOutputStream();
        this.erreurBrute = new ByteArrayOutputStream();
        System.setOut(new PrintStream(sortieBrute, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(erreurBrute, true, StandardCharsets.UTF_8));
    }

    /** Contenu de la sortie standard accumule depuis la creation de la capture. */
    public String sortie() {
        System.out.flush();
        return new String(sortieBrute.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Contenu de la sortie d'erreur accumule depuis la creation de la capture. */
    public String erreur() {
        System.err.flush();
        return new String(erreurBrute.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Restaure les flux d'origine. */
    @Override
    public void close() {
        System.setOut(sortieOriginale);
        System.setErr(erreurOriginale);
    }
}
