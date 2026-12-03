-- T07 (HU03): o Painel do coordenador mostra quando cada fluxo foi cadastrado e alterado e, no
-- rascunho duplicado, de qual fluxo ele partiu ("Rascunho criado em ... a partir da Matriz 2023").
-- Fluxos que já existiam ficam com a data desta migração.

ALTER TABLE fluxo
    ADD COLUMN criado_em     TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN atualizado_em TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Fluxo usado como base ao duplicar; some (vira nulo) se o fluxo base for removido
    ADD COLUMN fluxo_base_id BIGINT REFERENCES fluxo (id) ON DELETE SET NULL;
