package br.aps.fluxograma.model;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

/**
 * Planejamento de matrícula semestre a semestre (HU10, HU11). Nome único por aluno, no
 * máximo um principal por aluno; aponta para o fluxo em que foi montado.
 */
@Entity
@Table(name = "planejamento")
public class Planejamento {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "aluno_id", nullable = false)
	private Aluno aluno;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "fluxo_id", nullable = false)
	private Fluxo fluxo;

	@Column(nullable = false)
	private String nome;

	/** Semestre letivo do 1º semestre simulado (ex.: 2026.2). */
	@Column(name = "semestre_inicial", nullable = false)
	private String semestreInicial;

	@Column(nullable = false)
	private boolean principal;

	@Column(name = "criado_em", nullable = false)
	private Instant criadoEm;

	@Column(name = "atualizado_em", nullable = false)
	private Instant atualizadoEm;

	/** Associação "inclui": id da disciplina → semestre simulado (1 = {@code semestreInicial}). */
	@ElementCollection
	@CollectionTable(name = "planejamento_disciplina", joinColumns = @JoinColumn(name = "planejamento_id"))
	@MapKeyColumn(name = "disciplina_id")
	@Column(name = "semestre_simulado", nullable = false)
	private Map<Long, Integer> disciplinas = new HashMap<>();

	protected Planejamento() {
	}

	public Planejamento(Aluno aluno, Fluxo fluxo, String nome, String semestreInicial, Instant agora) {
		this.aluno = aluno;
		this.fluxo = fluxo;
		this.nome = nome;
		this.semestreInicial = semestreInicial;
		this.criadoEm = agora;
		this.atualizadoEm = agora;
	}

	public Long getId() {
		return id;
	}

	public Aluno getAluno() {
		return aluno;
	}

	public Fluxo getFluxo() {
		return fluxo;
	}

	public String getNome() {
		return nome;
	}

	public void setNome(String nome) {
		this.nome = nome;
	}

	public String getSemestreInicial() {
		return semestreInicial;
	}

	public boolean isPrincipal() {
		return principal;
	}

	public void setPrincipal(boolean principal) {
		this.principal = principal;
	}

	public Instant getCriadoEm() {
		return criadoEm;
	}

	public Instant getAtualizadoEm() {
		return atualizadoEm;
	}

	public void tocar(Instant agora) {
		this.atualizadoEm = agora;
	}

	public Map<Long, Integer> getDisciplinas() {
		return disciplinas;
	}

	/** Troca a seleção mantendo as linhas que não mudaram. */
	public void substituirDisciplinas(Map<Long, Integer> novas) {
		disciplinas.keySet().retainAll(novas.keySet());
		disciplinas.putAll(novas);
	}
}
