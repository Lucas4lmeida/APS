-- T09 (HU04): equivalência entre disciplinas de fluxos diferentes (docs/arquitetura.md, seção 3.2).
-- A relação é simétrica: o par é guardado uma vez, na ordem em que foi cadastrado, e o índice
-- único com LEAST/GREATEST impede o mesmo par na ordem inversa. "Fluxos diferentes" é conferido
-- no serviço, porque depende do fluxo de cada disciplina.

CREATE TABLE equivalencia (
    disciplina_id  BIGINT NOT NULL REFERENCES disciplina (id) ON DELETE CASCADE,
    equivalente_id BIGINT NOT NULL REFERENCES disciplina (id) ON DELETE CASCADE,
    CONSTRAINT pk_equivalencia PRIMARY KEY (disciplina_id, equivalente_id),
    CONSTRAINT ck_equivalencia_distintas CHECK (disciplina_id <> equivalente_id)
);

CREATE UNIQUE INDEX uk_equivalencia_par
    ON equivalencia (LEAST(disciplina_id, equivalente_id), GREATEST(disciplina_id, equivalente_id));

-- Busca das equivalências de uma disciplina pelo outro lado do par
CREATE INDEX ix_equivalencia_equivalente ON equivalencia (equivalente_id);
