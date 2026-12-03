package br.aps.fluxograma.model;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Período de matrícula de um curso (HU02). Datas inclusivas. */
@Entity
@Table(name = "periodo_matricula")
public class PeriodoMatricula {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "curso_id")
	private Curso curso;

	@Column(name = "semestre_letivo", nullable = false, length = 6)
	private String semestreLetivo;

	@Column(name = "data_inicio", nullable = false)
	private LocalDate dataInicio;

	@Column(name = "data_fim", nullable = false)
	private LocalDate dataFim;

	protected PeriodoMatricula() {
	}

	public PeriodoMatricula(Curso curso, String semestreLetivo, LocalDate dataInicio, LocalDate dataFim) {
		this.curso = curso;
		alterar(semestreLetivo, dataInicio, dataFim);
	}

	public void alterar(String semestreLetivo, LocalDate dataInicio, LocalDate dataFim) {
		this.semestreLetivo = semestreLetivo;
		this.dataInicio = dataInicio;
		this.dataFim = dataFim;
	}

	/** Aberto no dia {@code hoje}, contando o primeiro e o último dia. */
	public boolean abertoEm(LocalDate hoje) {
		return !hoje.isBefore(dataInicio) && !hoje.isAfter(dataFim);
	}

	public Long getId() {
		return id;
	}

	public Curso getCurso() {
		return curso;
	}

	public String getSemestreLetivo() {
		return semestreLetivo;
	}

	public LocalDate getDataInicio() {
		return dataInicio;
	}

	public LocalDate getDataFim() {
		return dataFim;
	}
}
