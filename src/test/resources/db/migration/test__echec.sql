-- =====================================================================
-- Fixture de test : ce script doit ECHOUER et faire annuler la transaction.
-- La derniere instruction vise une table inexistante : l'executeur intercepte
-- la SQLException, appelle rollback() puis leve une IllegalStateException.
--
-- Remarque H2 : le DDL y est valide implicitement, donc la table creee
-- ci-dessous survit au rollback. Ce que la transaction protege reellement,
-- ce sont les donnees : la ligne inseree ici doit disparaitre.
-- =====================================================================

-- Rend la fixture rejouable dans une meme JVM (base en memoire conservee).
DROP TABLE IF EXISTS table_rollback;

CREATE TABLE table_rollback (
    id BIGINT NOT NULL PRIMARY KEY
);

INSERT INTO table_rollback (id) VALUES (1);

INSERT INTO table_qui_n_existe_pas (id) VALUES (1);
