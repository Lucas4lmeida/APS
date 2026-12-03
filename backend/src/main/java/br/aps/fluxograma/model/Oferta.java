package br.aps.fluxograma.model;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * Disciplina ofertada num período de matrícula (HU05): professor ou responsável e os blocos de
 * horário, ou carga flexível (atividades sem horário fixo, que não entram em conflito).
 */
@Entity
@Table(name = "oferta")
public class Oferta {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "disciplina_id")
	private Disciplina disciplina;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "periodo_id")
	private PeriodoMatricula periodo;

	@Column(nullable = false)
	private String professor;

	@Column(name = "carga_flexivel", nullable = false)
	private boolean cargaFlexivel;

	@OneToMany(mappedBy = "oferta", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<BlocoHorario> blocos = new ArrayList<>();

	protected Oferta() {
	}

	public Oferta(Disciplina disciplina, PeriodoMatricula periodo, String professor, boolean cargaFlexivel) {
		this.disciplina = disciplina;
		this.periodo = periodo;
		this.professor = professor;
		this.cargaFlexivel = cargaFlexivel;
	}

	public void adicionarBloco(DiaSemana dia, LocalTime horaInicio, LocalTime horaFim) {
		blocos.add(new BlocoHorario(this, dia, horaInicio, horaFim));
	}

	public Long getId() {
		return id;
	}

	public Disciplina getDisciplina() {
		return disciplina;
	}

	public PeriodoMatricula getPeriodo() {
		return periodo;
	}

	public String getProfessor() {
		return professor;
	}

	public boolean isCargaFlexivel() {
		return cargaFlexivel;
	}

	public List<BlocoHorario> getBlocos() {
		return blocos;
	}
}
