package br.aps.fluxograma.service;

import java.util.Optional;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * HU20: guarda a disciplina removida no editor junto com o que a remoção apaga em cascata, para
 * "Descartar alterações" restaurar tudo com os mesmos ids. A cópia fica em
 * {@code disciplina_removida} (V2_08) e é feita e lida em SQL, linha a linha como estava.
 */
@Component
class LixeiraDisciplinas {

	/** Cópias mais antigas que isso não servem mais para descartar e são apagadas. */
	private static final String VALIDADE = "30 days";

	private final JdbcClient jdbc;

	LixeiraDisciplinas(DataSource dataSource) {
		this.jdbc = JdbcClient.create(dataSource);
	}

	/** Cópia mais recente da disciplina removida. */
	record Removida(long id, long fluxoId, String codigo, Integer semestre, int posicao) {
	}

	/**
	 * Copia a disciplina e as suas ligações. Chamar antes de apagá-la. {@code posicao} é o lugar
	 * dela na linha (a partir de 0), que nem sempre é a ordem gravada (o seed começa em 1).
	 */
	void guardar(long disciplinaId, int posicao) {
		jdbc.sql("DELETE FROM disciplina_removida WHERE removida_em < now() - CAST(:validade AS interval)")
			.param("validade", VALIDADE)
			.update();
		jdbc.sql("""
				INSERT INTO disciplina_removida (fluxo_id, disciplina_id, dados)
				SELECT d.fluxo_id, d.id, jsonb_build_object(
				    'disciplina', to_jsonb(d),
				    'posicao', CAST(:posicao AS integer),
				    'preRequisitos', (SELECT COALESCE(jsonb_agg(to_jsonb(p)), '[]') FROM pre_requisito p
				                      WHERE p.disciplina_id = d.id OR p.requisito_id = d.id),
				    'equivalencias', (SELECT COALESCE(jsonb_agg(to_jsonb(e)), '[]') FROM equivalencia e
				                      WHERE e.disciplina_id = d.id OR e.equivalente_id = d.id),
				    'ofertas', (SELECT COALESCE(jsonb_agg(to_jsonb(o)), '[]') FROM oferta o
				                WHERE o.disciplina_id = d.id),
				    'blocos', (SELECT COALESCE(jsonb_agg(to_jsonb(b)), '[]') FROM bloco_horario b
				               JOIN oferta o ON o.id = b.oferta_id WHERE o.disciplina_id = d.id),
				    'planejamentos', (SELECT COALESCE(jsonb_agg(to_jsonb(pd)), '[]') FROM planejamento_disciplina pd
				                      WHERE pd.disciplina_id = d.id))
				FROM disciplina d
				WHERE d.id = :id
				""").param("id", disciplinaId).param("posicao", posicao).update();
	}

	Optional<Removida> ultima(long disciplinaId) {
		return jdbc.sql("""
				SELECT id, fluxo_id, dados -> 'disciplina' ->> 'codigo' AS codigo,
				       CAST(dados -> 'disciplina' ->> 'semestre' AS integer) AS semestre,
				       CAST(dados ->> 'posicao' AS integer) AS posicao
				FROM disciplina_removida
				WHERE disciplina_id = :id
				ORDER BY id DESC
				LIMIT 1
				""")
			.param("id", disciplinaId)
			.query((rs, i) -> new Removida(rs.getLong("id"), rs.getLong("fluxo_id"), rs.getString("codigo"),
					(Integer) rs.getObject("semestre"), rs.getInt("posicao")))
			.optional();
	}

	/**
	 * Recoloca a disciplina (mesmo id, posição, tipo e pendência) e as ligações cujo outro lado
	 * ainda existe. Quem chama confere antes o código e o semestre.
	 */
	void restaurar(long removidaId) {
		executar("""
				INSERT INTO disciplina
				SELECT (jsonb_populate_record(NULL::disciplina, dados -> 'disciplina')).*
				FROM disciplina_removida WHERE id = :id
				""", removidaId);
		executar("""
				INSERT INTO pre_requisito
				SELECT r.* FROM disciplina_removida s,
				     jsonb_populate_recordset(NULL::pre_requisito, s.dados -> 'preRequisitos') r
				WHERE s.id = :id
				  AND EXISTS (SELECT 1 FROM disciplina WHERE id = r.disciplina_id)
				  AND EXISTS (SELECT 1 FROM disciplina WHERE id = r.requisito_id)
				ON CONFLICT DO NOTHING
				""", removidaId);
		executar("""
				INSERT INTO equivalencia
				SELECT r.* FROM disciplina_removida s,
				     jsonb_populate_recordset(NULL::equivalencia, s.dados -> 'equivalencias') r
				WHERE s.id = :id
				  AND EXISTS (SELECT 1 FROM disciplina WHERE id = r.disciplina_id)
				  AND EXISTS (SELECT 1 FROM disciplina WHERE id = r.equivalente_id)
				ON CONFLICT DO NOTHING
				""", removidaId);
		executar("""
				INSERT INTO oferta
				SELECT r.* FROM disciplina_removida s,
				     jsonb_populate_recordset(NULL::oferta, s.dados -> 'ofertas') r
				WHERE s.id = :id
				  AND EXISTS (SELECT 1 FROM periodo_matricula WHERE id = r.periodo_id)
				ON CONFLICT DO NOTHING
				""", removidaId);
		executar("""
				INSERT INTO bloco_horario
				SELECT r.* FROM disciplina_removida s,
				     jsonb_populate_recordset(NULL::bloco_horario, s.dados -> 'blocos') r
				WHERE s.id = :id
				  AND EXISTS (SELECT 1 FROM oferta WHERE id = r.oferta_id)
				ON CONFLICT DO NOTHING
				""", removidaId);
		executar("""
				INSERT INTO planejamento_disciplina
				SELECT r.* FROM disciplina_removida s,
				     jsonb_populate_recordset(NULL::planejamento_disciplina, s.dados -> 'planejamentos') r
				WHERE s.id = :id
				  AND EXISTS (SELECT 1 FROM planejamento WHERE id = r.planejamento_id)
				ON CONFLICT DO NOTHING
				""", removidaId);
		executar("DELETE FROM disciplina_removida WHERE id = :id", removidaId);
	}

	private void executar(String sql, long removidaId) {
		jdbc.sql(sql).param("id", removidaId).update();
	}
}
