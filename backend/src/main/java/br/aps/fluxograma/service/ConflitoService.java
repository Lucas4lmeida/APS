package br.aps.fluxograma.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.ConflitoDtos.Conflito;
import br.aps.fluxograma.dto.ConflitoDtos.ConflitosResposta;
import br.aps.fluxograma.dto.ConflitoDtos.DisciplinaConflito;
import br.aps.fluxograma.dto.ConflitoDtos.TipoConflito;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.BlocoHorario;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.HorarioIndisponivel;
import br.aps.fluxograma.model.Oferta;
import br.aps.fluxograma.model.PeriodoMatricula;
import br.aps.fluxograma.model.Planejamento;
import br.aps.fluxograma.model.regras.ConflitoHorario;
import br.aps.fluxograma.model.regras.ConflitoHorario.Bloco;
import br.aps.fluxograma.model.regras.SemestreLetivo;
import br.aps.fluxograma.repository.HorarioIndisponivelRepository;
import br.aps.fluxograma.repository.OfertaRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;
import br.aps.fluxograma.repository.PlanejamentoRepository;
import br.aps.fluxograma.security.UsuarioAutenticado;

/**
 * Conflitos de horário do semestre do planejamento que cai no período de matrícula (HU16, HU17):
 * entre as disciplinas selecionadas e com os horários indisponíveis do aluno. Ofertas com carga
 * flexível e disciplinas sem oferta no período não entram.
 */
@Service
public class ConflitoService {

	private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

	private static final Comparator<Conflito> ORDEM = Comparator.comparing(Conflito::dia)
		.thenComparing(Conflito::horaInicio)
		.thenComparing(c -> c.disciplinas().get(0).codigo());

	private final PlanejamentoRepository planejamentoRepository;

	private final PeriodoMatriculaRepository periodoRepository;

	private final OfertaRepository ofertaRepository;

	private final HorarioIndisponivelRepository horarioRepository;

	private final Clock relogio;

	public ConflitoService(PlanejamentoRepository planejamentoRepository,
			PeriodoMatriculaRepository periodoRepository, OfertaRepository ofertaRepository,
			HorarioIndisponivelRepository horarioRepository, Clock relogio) {
		this.planejamentoRepository = planejamentoRepository;
		this.periodoRepository = periodoRepository;
		this.ofertaRepository = ofertaRepository;
		this.horarioRepository = horarioRepository;
		this.relogio = relogio;
	}

	@Transactional(readOnly = true)
	public ConflitosResposta listar(Long planejamentoId, Long periodoId, UsuarioAutenticado usuario) {
		Planejamento planejamento = planejamentoRepository.findById(planejamentoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Planejamento não encontrado"));
		if (!usuario.ehAluno() || !planejamento.getAluno().getId().equals(usuario.id())) {
			throw ApiException.proibido("Acesso negado: o aluno só acessa os próprios planejamentos");
		}
		PeriodoMatricula periodo = periodo(planejamento, periodoId);
		boolean aberto = periodo.abertoEm(LocalDate.now(relogio));
		Integer semestre = semestreDoPeriodo(planejamento, periodo);
		List<Conflito> conflitos = aberto && semestre != null ? calcular(planejamento, periodo, semestre) : List.of();
		return new ConflitosResposta(planejamento.getId(), periodo.getId(), periodo.getSemestreLetivo(), aberto,
				semestre, conflitos);
	}

	/**
	 * "Confirmar seleção" (HU16): só com o período aberto e sem conflitos. Chamado depois de
	 * gravar a seleção, na mesma transação, então a recusa desfaz a gravação.
	 */
	public void exigirConfirmavel(Planejamento planejamento, Long periodoId) {
		PeriodoMatricula periodo = periodo(planejamento, periodoId);
		if (!periodo.abertoEm(LocalDate.now(relogio))) {
			throw ApiException.conflito("O período de matrícula " + periodo.getSemestreLetivo() + " não está aberto");
		}
		Integer semestre = semestreDoPeriodo(planejamento, periodo);
		if (semestre == null) {
			return;
		}
		List<Conflito> conflitos = calcular(planejamento, periodo, semestre);
		if (!conflitos.isEmpty()) {
			String campo = "semestres[" + (semestre - 1) + "].disciplinas";
			throw ApiException.conflito("Resolva os conflitos de horário antes de confirmar a seleção",
					conflitos.stream().map(c -> DetalheErro.campo(campo, c.mensagem())).toList());
		}
	}

	private PeriodoMatricula periodo(Planejamento planejamento, Long periodoId) {
		PeriodoMatricula periodo = periodoRepository.findById(periodoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Período de matrícula não encontrado"));
		if (!periodo.getCurso().getId().equals(planejamento.getFluxo().getCurso().getId())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O período precisa ser do curso do planejamento",
					List.of(DetalheErro.campo("periodoId", "Escolha um período do curso do planejamento")));
		}
		return periodo;
	}

	/** Semestre simulado (1 = semestre inicial) com o mesmo semestre letivo do período, se o planejamento chega nele. */
	private static Integer semestreDoPeriodo(Planejamento planejamento, PeriodoMatricula periodo) {
		SemestreLetivo inicial = SemestreLetivo.parse(planejamento.getSemestreInicial());
		SemestreLetivo alvo = SemestreLetivo.parse(periodo.getSemestreLetivo());
		int quantidade = planejamento.getDisciplinas().values().stream().mapToInt(Integer::intValue).max().orElse(0);
		for (int n = 1; n <= quantidade; n++) {
			if (inicial.somar(n - 1).equals(alvo)) {
				return n;
			}
		}
		return null;
	}

	private List<Conflito> calcular(Planejamento planejamento, PeriodoMatricula periodo, int semestre) {
		Set<Long> selecionadas = planejamento.getDisciplinas()
			.entrySet()
			.stream()
			.filter(e -> e.getValue() == semestre)
			.map(Map.Entry::getKey)
			.collect(Collectors.toSet());
		List<Oferta> ofertas = ofertaRepository.findDoPeriodoEFluxo(periodo.getId(), planejamento.getFluxo().getId())
			.stream()
			.filter(o -> selecionadas.contains(o.getDisciplina().getId()) && !o.isCargaFlexivel())
			.sorted(Comparator.comparing(o -> o.getDisciplina().getCodigo()))
			.toList();

		List<Conflito> conflitos = new ArrayList<>();
		for (int i = 0; i < ofertas.size(); i++) {
			Oferta a = ofertas.get(i);
			for (int j = i + 1; j < ofertas.size(); j++) {
				Oferta b = ofertas.get(j);
				for (BlocoHorario x : a.getBlocos()) {
					for (BlocoHorario y : b.getBlocos()) {
						if (ConflitoHorario.conflitam(x.comoBloco(), y.comoBloco())) {
							conflitos.add(entreDisciplinas(a.getDisciplina(), b.getDisciplina(), x.comoBloco(),
									y.comoBloco()));
						}
					}
				}
			}
		}
		List<HorarioIndisponivel> indisponiveis = horarioRepository.findByAlunoId(planejamento.getAluno().getId());
		for (Oferta o : ofertas) {
			for (BlocoHorario x : o.getBlocos()) {
				for (HorarioIndisponivel h : indisponiveis) {
					Bloco y = new Bloco(h.getDia(), h.getHoraInicio(), h.getHoraFim());
					if (ConflitoHorario.conflitam(x.comoBloco(), y)) {
						conflitos.add(comIndisponivel(o.getDisciplina(), h, x.comoBloco(), y));
					}
				}
			}
		}
		conflitos.sort(ORDEM);
		return conflitos;
	}

	private static Conflito entreDisciplinas(Disciplina a, Disciplina b, Bloco x, Bloco y) {
		LocalTime inicio = max(x.inicio(), y.inicio());
		LocalTime fim = min(x.fim(), y.fim());
		String mensagem = a.getCodigo() + " e " + b.getCodigo() + " têm aula no mesmo horário: " + x.dia() + " "
				+ intervalo(inicio, fim);
		return new Conflito(TipoConflito.ENTRE_DISCIPLINAS, List.of(disciplina(a), disciplina(b)), null, x.dia(),
				inicio, fim, mensagem);
	}

	private static Conflito comIndisponivel(Disciplina d, HorarioIndisponivel h, Bloco x, Bloco y) {
		LocalTime inicio = max(x.inicio(), y.inicio());
		LocalTime fim = min(x.fim(), y.fim());
		String mensagem = d.getCodigo() + " tem aula num horário indisponível: " + x.dia() + " "
				+ intervalo(inicio, fim);
		return new Conflito(TipoConflito.HORARIO_INDISPONIVEL, List.of(disciplina(d)), h.getId(), x.dia(), inicio,
				fim, mensagem);
	}

	private static DisciplinaConflito disciplina(Disciplina d) {
		return new DisciplinaConflito(d.getId(), d.getCodigo(), d.getNome());
	}

	private static String intervalo(LocalTime inicio, LocalTime fim) {
		return HORA.format(inicio) + "–" + HORA.format(fim);
	}

	private static LocalTime max(LocalTime a, LocalTime b) {
		return a.isAfter(b) ? a : b;
	}

	private static LocalTime min(LocalTime a, LocalTime b) {
		return a.isBefore(b) ? a : b;
	}
}
