package br.aps.fluxograma.model;

import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Bloco da rotina em que o aluno não pode ter aula (HU17). */
@Entity
@Table(name = "horario_indisponivel")
public class HorarioIndisponivel {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "aluno_id")
	private Aluno aluno;

	@Enumerated(EnumType.STRING)
	@Column(name = "dia_semana", nullable = false, length = 3)
	private DiaSemana dia;

	@Column(name = "hora_inicio", nullable = false)
	private LocalTime horaInicio;

	@Column(name = "hora_fim", nullable = false)
	private LocalTime horaFim;

	protected HorarioIndisponivel() {
	}

	public HorarioIndisponivel(Aluno aluno, DiaSemana dia, LocalTime horaInicio, LocalTime horaFim) {
		this.aluno = aluno;
		alterar(dia, horaInicio, horaFim);
	}

	public void alterar(DiaSemana dia, LocalTime horaInicio, LocalTime horaFim) {
		this.dia = dia;
		this.horaInicio = horaInicio;
		this.horaFim = horaFim;
	}

	public Long getId() {
		return id;
	}

	public Aluno getAluno() {
		return aluno;
	}

	public DiaSemana getDia() {
		return dia;
	}

	public LocalTime getHoraInicio() {
		return horaInicio;
	}

	public LocalTime getHoraFim() {
		return horaFim;
	}
}
