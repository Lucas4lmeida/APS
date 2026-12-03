package br.aps.fluxograma.model;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/**
 * Duas disciplinas de fluxos diferentes com o mesmo conteúdo (HU04). A relação é simétrica:
 * {@link #outraPonta(Long)} devolve o lado oposto a uma disciplina, seja qual for a ordem gravada.
 */
@Entity
@Table(name = "equivalencia")
public class Equivalencia {

	@EmbeddedId
	private EquivalenciaId id;

	@MapsId("disciplinaId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "disciplina_id")
	private Disciplina disciplina;

	@MapsId("equivalenteId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "equivalente_id")
	private Disciplina equivalente;

	protected Equivalencia() {
	}

	public Equivalencia(Disciplina disciplina, Disciplina equivalente) {
		this.id = new EquivalenciaId(disciplina.getId(), equivalente.getId());
		this.disciplina = disciplina;
		this.equivalente = equivalente;
	}

	public EquivalenciaId getId() {
		return id;
	}

	public Disciplina getDisciplina() {
		return disciplina;
	}

	public Disciplina getEquivalente() {
		return equivalente;
	}

	/** A disciplina do par que pertence ao fluxo informado (a outra fica com {@link #outraPonta}). */
	public Disciplina doFluxo(Long fluxoId) {
		return disciplina.getFluxo().getId().equals(fluxoId) ? disciplina : equivalente;
	}

	public Disciplina outraPonta(Long disciplinaId) {
		return disciplina.getId().equals(disciplinaId) ? equivalente : disciplina;
	}
}
