package br.aps.fluxograma.model;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class EquivalenciaId implements Serializable {

	@Column(name = "disciplina_id")
	private Long disciplinaId;

	@Column(name = "equivalente_id")
	private Long equivalenteId;

	protected EquivalenciaId() {
	}

	public EquivalenciaId(Long disciplinaId, Long equivalenteId) {
		this.disciplinaId = disciplinaId;
		this.equivalenteId = equivalenteId;
	}

	public Long getDisciplinaId() {
		return disciplinaId;
	}

	public Long getEquivalenteId() {
		return equivalenteId;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof EquivalenciaId outro && Objects.equals(disciplinaId, outro.disciplinaId)
				&& Objects.equals(equivalenteId, outro.equivalenteId);
	}

	@Override
	public int hashCode() {
		return Objects.hash(disciplinaId, equivalenteId);
	}
}
