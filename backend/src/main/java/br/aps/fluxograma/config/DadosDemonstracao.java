package br.aps.fluxograma.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import br.aps.fluxograma.dto.CriacaoFluxoDtos.NovoFluxoRequest;
import br.aps.fluxograma.dto.EditorFluxoDtos.DisciplinaRequest;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.dto.HorarioDtos.HorarioRequest;
import br.aps.fluxograma.dto.OfertaDtos.BlocoDto;
import br.aps.fluxograma.dto.OfertaDtos.OfertaRequest;
import br.aps.fluxograma.dto.PeriodoDtos.PeriodoRequest;
import br.aps.fluxograma.dto.PeriodoDtos.PeriodoResposta;
import br.aps.fluxograma.dto.PlanejamentoDtos.CriarPlanejamentoRequest;
import br.aps.fluxograma.dto.PlanejamentoDtos.SemestreRequest;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.DiaSemana;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.Papel;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.model.regras.SemestreLetivo;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;
import br.aps.fluxograma.repository.UsuarioRepository;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.CriacaoFluxoService;
import br.aps.fluxograma.service.EditorFluxoService;
import br.aps.fluxograma.service.EquivalenciaService;
import br.aps.fluxograma.service.HorarioIndisponivelService;
import br.aps.fluxograma.service.OfertaService;
import br.aps.fluxograma.service.PeriodoMatriculaService;
import br.aps.fluxograma.service.PlanejamentoService;

/**
 * Dados para apresentar o sistema (perfil {@code demo}, junto com o {@code dev}): com eles todas as
 * telas têm o que mostrar, inclusive a Matrícula do período e a Troca de fluxo.
 * <ul>
 * <li>período de matrícula do próximo semestre letivo, aberto desde 3 dias antes da carga até 25
 * dias depois;</li>
 * <li>uma matriz nova publicada, duplicada da 2023.1 com uma disciplina a mais (CC299): ela passa a
 * ser a Atual e a 2023.1, do aluno de demonstração, fica Em acompanhamento; e as equivalências
 * entre as duas, menos as de CC131 e CC134 (para a troca ter cursadas sem equivalência);</li>
 * <li>ofertas do 5º semestre e de três optativas da 2023.1, com um conflito de horário às terças
 * e quintas e uma atividade de carga flexível;</li>
 * <li>para o aluno de demonstração: um horário indisponível às sextas à tarde, que conflita com uma
 * oferta, e um planejamento principal com o 5º semestre.</li>
 * </ul>
 * Tudo passa pelos serviços da aplicação, com as mesmas regras da API. Roda uma vez: se o curso já
 * tem período de matrícula, não faz nada (para recomeçar, apague o banco).
 */
@Component
@Profile("dev & demo")
@Order(2)
public class DadosDemonstracao implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DadosDemonstracao.class);

	/** Sem equivalência na matriz nova: aparecem como cursadas que não vão junto na troca. */
	static final Set<String> SEM_EQUIVALENCIA = Set.of("CC131", "CC134");

	static final String DISCIPLINA_NOVA = "CC299";

	static final String PLANEJAMENTO = "Plano principal";

	/** Dias e horários das ofertas, na ordem das disciplinas do 5º semestre. TER/QUI 09–11 cruza com 08–10 e 10–12. */
	private static final List<Horario> HORARIOS = List.of(new Horario("08:00", "10:00", DiaSemana.SEG, DiaSemana.QUA),
			new Horario("10:00", "12:00", DiaSemana.SEG, DiaSemana.QUA),
			new Horario("08:00", "10:00", DiaSemana.TER, DiaSemana.QUI),
			new Horario("14:00", "16:00", DiaSemana.QUA, DiaSemana.SEX),
			new Horario("10:00", "12:00", DiaSemana.TER, DiaSemana.QUI),
			new Horario("09:00", "11:00", DiaSemana.TER, DiaSemana.QUI));

	/** Nomes fictícios, só para a demonstração. */
	private static final List<String> PROFESSORES = List.of("Profa. Helena Duarte", "Prof. Rafael Couto",
			"Profa. Beatriz Lemos", "Prof. Caio Mendes", "Profa. Lívia Prado", "Prof. Tiago Borges",
			"Profa. Renata Alves", "Prof. Bruno Sales");

	private record Horario(String inicio, String fim, DiaSemana... dias) {

		List<BlocoDto> blocos() {
			List<BlocoDto> blocos = new ArrayList<>();
			for (DiaSemana dia : dias) {
				blocos.add(new BlocoDto(dia, LocalTime.parse(inicio), LocalTime.parse(fim)));
			}
			return blocos;
		}
	}

	private final CursoRepository cursoRepository;

	private final FluxoRepository fluxoRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final UsuarioRepository usuarioRepository;

	private final AlunoRepository alunoRepository;

	private final PeriodoMatriculaRepository periodoRepository;

	private final PeriodoMatriculaService periodoService;

	private final CriacaoFluxoService criacaoFluxo;

	private final EditorFluxoService editor;

	private final EquivalenciaService equivalencias;

	private final OfertaService ofertas;

	private final HorarioIndisponivelService horarios;

	private final PlanejamentoService planejamentos;

	private final TransactionTemplate transacao;

	private final Clock relogio;

	public DadosDemonstracao(CursoRepository cursoRepository, FluxoRepository fluxoRepository,
			DisciplinaRepository disciplinaRepository, UsuarioRepository usuarioRepository,
			AlunoRepository alunoRepository, PeriodoMatriculaRepository periodoRepository,
			PeriodoMatriculaService periodoService, CriacaoFluxoService criacaoFluxo, EditorFluxoService editor,
			EquivalenciaService equivalencias, OfertaService ofertas, HorarioIndisponivelService horarios,
			PlanejamentoService planejamentos, TransactionTemplate transacao, Clock relogio) {
		this.cursoRepository = cursoRepository;
		this.fluxoRepository = fluxoRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.usuarioRepository = usuarioRepository;
		this.alunoRepository = alunoRepository;
		this.periodoRepository = periodoRepository;
		this.periodoService = periodoService;
		this.criacaoFluxo = criacaoFluxo;
		this.editor = editor;
		this.equivalencias = equivalencias;
		this.ofertas = ofertas;
		this.horarios = horarios;
		this.planejamentos = planejamentos;
		this.transacao = transacao;
		this.relogio = relogio;
	}

	@Override
	public void run(ApplicationArguments args) {
		Curso curso = cursoRepository.findByCodigo(DadosDesenvolvimento.CURSO_CODIGO).orElseThrow();
		if (!periodoRepository.findByCursoIdOrderByDataInicioDesc(curso.getId()).isEmpty()) {
			log.info("Dados de demonstração já carregados (o curso {} tem período de matrícula)", curso.getCodigo());
			return;
		}
		transacao.executeWithoutResult(status -> carregar(curso));
	}

	private void carregar(Curso curso) {
		UsuarioAutenticado admin = new UsuarioAutenticado(
				usuarioRepository.findByEmailIgnoreCase(DadosDesenvolvimento.ADMIN_EMAIL).orElseThrow().getId(),
				Papel.ADMIN_INSTITUCIONAL);
		Fluxo atual = fluxoRepository.findByCursoIdAndNome(curso.getId(), DadosDesenvolvimento.FLUXO_NOME).orElseThrow();

		LocalDate hoje = LocalDate.now(relogio);
		SemestreLetivo semestre = SemestreLetivo.proximoAComecar(hoje);
		PeriodoResposta periodo = periodoService.criar(curso.getId(),
				new PeriodoRequest(semestre.toString(), hoje.minusDays(3), hoje.plusDays(25)));

		Fluxo nova = matrizNova(curso, atual, semestre.somar(1), admin);
		int pares = equivaler(atual, nova, admin);
		List<Disciplina> ofertadas = ofertar(periodo.id(), atual, admin);
		aluno(ofertadas);

		log.info("Dados de demonstração: período {} aberto até {}, matriz {} publicada com {} equivalências, {} ofertas",
				periodo.semestreLetivo(), periodo.dataFim(), nova.getNome(), pares, ofertadas.size());
	}

	/** Duplica a matriz 2023.1, acrescenta CC299 no 5º semestre e publica (vira a Atual do curso). */
	private Fluxo matrizNova(Curso curso, Fluxo atual, SemestreLetivo vigencia, UsuarioAutenticado admin) {
		FluxoDetalhe criada = criacaoFluxo.criar(curso.getId(), new NovoFluxoRequest(vigencia.toString(),
				vigencia.toString(), 1, atual.getCreditosOptativosExigidos(), atual.getId()), admin);
		Long requisito = disciplinaRepository.findByFluxoIdAndCodigo(criada.id(), "CC130").orElseThrow().getId();
		editor.adicionarDisciplina(criada.id(), new DisciplinaRequest(DISCIPLINA_NOVA, "Ciência de Dados", 4, 68,
				TipoDisciplina.OBRIGATORIA, 5, null, List.of(requisito), null), admin);
		editor.publicar(criada.id(), admin);
		return fluxoRepository.findById(criada.id()).orElseThrow();
	}

	/** Mesmo código nas duas matrizes = mesma disciplina, menos as de {@link #SEM_EQUIVALENCIA}. */
	private int equivaler(Fluxo atual, Fluxo nova, UsuarioAutenticado admin) {
		Map<String, Disciplina> daNova = disciplinasPorCodigo(nova);
		int pares = 0;
		for (Disciplina d : disciplinaRepository.findByFluxoComPreRequisitos(atual.getId())) {
			Disciplina equivalente = daNova.get(d.getCodigo());
			if (d.getTipo() != TipoDisciplina.EXTERNA && equivalente != null
					&& !SEM_EQUIVALENCIA.contains(d.getCodigo())) {
				equivalencias.cadastrar(d.getId(), equivalente.getId(), admin);
				pares++;
			}
		}
		return pares;
	}

	/** O 5º semestre (o próximo do aluno de demonstração) e três optativas, uma delas de carga flexível. */
	private List<Disciplina> ofertar(Long periodoId, Fluxo atual, UsuarioAutenticado admin) {
		List<Disciplina> todas = disciplinaRepository.findByFluxoComPreRequisitos(atual.getId());
		List<Disciplina> quinto = todas.stream()
			.filter(d -> d.getTipo() == TipoDisciplina.OBRIGATORIA && d.getSemestre() == 5)
			.sorted(Comparator.comparingInt(Disciplina::getOrdem))
			.toList();
		List<Disciplina> optativas = todas.stream()
			.filter(d -> d.getTipo() == TipoDisciplina.OPTATIVA)
			.sorted(Comparator.comparingInt(Disciplina::getOrdem))
			.limit(3)
			.toList();

		List<OfertaRequest> pedidas = new ArrayList<>();
		List<Disciplina> ofertadas = new ArrayList<>();
		for (int i = 0; i < quinto.size(); i++) {
			pedidas.add(new OfertaRequest(quinto.get(i).getId(), PROFESSORES.get(i % PROFESSORES.size()), false,
					HORARIOS.get(i % HORARIOS.size()).blocos()));
			ofertadas.add(quinto.get(i));
		}
		for (int i = 0; i < optativas.size(); i++) {
			Disciplina d = optativas.get(i);
			boolean flexivel = i == 0;
			pedidas.add(new OfertaRequest(d.getId(), flexivel ? "Coordenação do curso" : PROFESSORES.get(6 + i % 2),
					flexivel, flexivel ? List.of() : new Horario("18:30", "20:10", DiaSemana.SEG, DiaSemana.QUA).blocos()));
			ofertadas.add(d);
		}
		ofertas.substituir(periodoId, atual.getId(), pedidas, admin);
		return ofertadas;
	}

	/** Horário indisponível às sextas à tarde (conflita com a oferta QUA/SEX 14–16) e o planejamento principal. */
	private void aluno(List<Disciplina> ofertadas) {
		Long alunoId = alunoRepository.findByMatricula(DadosDesenvolvimento.ALUNO_MATRICULA).orElseThrow().getId();
		horarios.cadastrar(alunoId, new HorarioRequest(DiaSemana.SEX, LocalTime.of(14, 0), LocalTime.of(18, 0)));
		List<Long> quinto = ofertadas.stream()
			.filter(d -> d.getTipo() == TipoDisciplina.OBRIGATORIA)
			.map(Disciplina::getId)
			.toList();
		planejamentos.criar(alunoId,
				new CriarPlanejamentoRequest(PLANEJAMENTO, true, List.of(new SemestreRequest(quinto)), null));
	}

	private Map<String, Disciplina> disciplinasPorCodigo(Fluxo fluxo) {
		return disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId())
			.stream()
			.collect(Collectors.toMap(Disciplina::getCodigo, Function.identity()));
	}
}
