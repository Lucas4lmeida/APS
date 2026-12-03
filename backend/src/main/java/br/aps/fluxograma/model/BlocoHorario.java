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

import br.aps.fluxograma.model.regras.ConflitoHorario;

/** Dia e intervalo de aula de uma oferta (HU05), no mesmo formato do horário indisponível. */
@Entity
@Table(name = "bloco_horario")
public class BlocoHorario {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "oferta_id")
	private Oferta oferta;

	@Enumerated(EnumType.STRING)
	@Column(name = "dia_semana", nullable = false, length = 3)
	private DiaSemana dia;

	@Column(name = "hora_inicio", nullable = false)
	private LocalTime horaInicio;

	@Column(name = "hora_fim", nullable = false)
	private LocalTime horaFim;

	protected BlocoHorario() {
	}

	BlocoHorario(Oferta oferta, DiaSemana dia, LocalTime horaInicio, LocalTime horaFim) {
		this.oferta = oferta;
		this.dia = dia;
		this.horaInicio = horaInicio;
		this.horaFim = horaFim;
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

	/** Para a detecção de conflitos (T18). */
	public ConflitoHorario.Bloco comoBloco() {
		return new ConflitoHorario.Bloco(dia, horaInicio, horaFim);
	}
}
