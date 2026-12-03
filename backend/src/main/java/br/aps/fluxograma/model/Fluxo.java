package br.aps.fluxograma.model;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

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

/** Uma versão da matriz curricular de um curso (ex.: 2023.1). */
@Entity
@Table(name = "fluxo")
public class Fluxo {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "curso_id", nullable = false)
	private Curso curso;

	@Column(nullable = false)
	private String nome;

	/** Semestre letivo em que a matriz passa a valer (ex.: 2023.1). */
	@Column(name = "vigencia_inicio", nullable = false)
	private String vigenciaInicio;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private StatusFluxo status;

	@Column(name = "creditos_optativos_exigidos", nullable = false)
	private int creditosOptativosExigidos;

	@CreationTimestamp
	@Column(name = "criado_em", nullable = false, updatable = false)
	private Instant criadoEm;

	@UpdateTimestamp
	@Column(name = "atualizado_em", nullable = false)
	private Instant atualizadoEm;

	/** Fluxo do qual este foi duplicado (HU03); nulo se criado do zero ou por CSV. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "fluxo_base_id")
	private Fluxo fluxoBase;

	protected Fluxo() {
	}

	public Fluxo(Curso curso, String nome, String vigenciaInicio, StatusFluxo status, int creditosOptativosExigidos) {
		this.curso = curso;
		this.nome = nome;
		this.vigenciaInicio = vigenciaInicio;
		this.status = status;
		this.creditosOptativosExigidos = creditosOptativosExigidos;
	}

	public Long getId() {
		return id;
	}

	public Curso getCurso() {
		return curso;
	}

	public String getNome() {
		return nome;
	}

	public String getVigenciaInicio() {
		return vigenciaInicio;
	}

	public StatusFluxo getStatus() {
		return status;
	}

	public boolean isPublicado() {
		return status == StatusFluxo.PUBLICADO;
	}

	public int getCreditosOptativosExigidos() {
		return creditosOptativosExigidos;
	}

	public Instant getCriadoEm() {
		return criadoEm;
	}

	public Instant getAtualizadoEm() {
		return atualizadoEm;
	}

	public Fluxo getFluxoBase() {
		return fluxoBase;
	}

	public void duplicadoDe(Fluxo base) {
		this.fluxoBase = base;
	}

	/**
	 * Para quem altera semestres ou disciplinas sem mexer na linha do fluxo (editor, HU20): marca
	 * o fluxo como alterado, e o {@code atualizado_em} é gravado no próximo flush.
	 */
	public void registrarAlteracao() {
		this.atualizadoEm = Instant.now();
	}

	public void alterarDados(String nome, String vigenciaInicio, int creditosOptativosExigidos) {
		this.nome = nome;
		this.vigenciaInicio = vigenciaInicio;
		this.creditosOptativosExigidos = creditosOptativosExigidos;
	}

	/** Torna o fluxo visível para os alunos (HU20); quem confere os avisos é o serviço. */
	public void publicar() {
		this.status = StatusFluxo.PUBLICADO;
	}
}
