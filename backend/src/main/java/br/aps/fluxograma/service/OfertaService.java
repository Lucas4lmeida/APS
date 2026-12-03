package br.aps.fluxograma.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.OfertaDtos.BlocoDto;
import br.aps.fluxograma.dto.OfertaDtos.OfertaRequest;
import br.aps.fluxograma.dto.OfertaDtos.OfertaResposta;
import br.aps.fluxograma.dto.OfertaDtos.OfertasResposta;
import br.aps.fluxograma.dto.OfertaDtos.PeriodoResumo;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Aluno;
import br.aps.fluxograma.model.BlocoHorario;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.Oferta;
import br.aps.fluxograma.model.PeriodoMatricula;
import br.aps.fluxograma.model.TipoDisciplina;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.OfertaRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;

/**
 * HU05: a coordenação define, por período de matrícula e fluxo, quais disciplinas são ofertadas,
 * com horário (ou carga flexível) e professor/responsável. O conjunto é salvo de uma vez e só
 * quando todas as ofertas estão completas (422 com um detalhe por campo).
 */
@Service
public class OfertaService {

	private static final Comparator<BlocoDto> ORDEM_BLOCOS = Comparator.comparing(BlocoDto::dia)
		.thenComparing(BlocoDto::horaInicio);

	private final OfertaRepository ofertaRepository;

	private final PeriodoMatriculaRepository periodoRepository;

	private final FluxoRepository fluxoRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final AutorizacaoCurso autorizacaoCurso;

	private final AlunoRepository alunoRepository;

	private final Clock relogio;

	public OfertaService(OfertaRepository ofertaRepository, PeriodoMatriculaRepository periodoRepository,
			FluxoRepository fluxoRepository, DisciplinaRepository disciplinaRepository,
			AutorizacaoCurso autorizacaoCurso, AlunoRepository alunoRepository, Clock relogio) {
		this.ofertaRepository = ofertaRepository;
		this.periodoRepository = periodoRepository;
		this.fluxoRepository = fluxoRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.autorizacaoCurso = autorizacaoCurso;
		this.alunoRepository = alunoRepository;
		this.relogio = relogio;
	}

	@Transactional(readOnly = true)
	public OfertasResposta listar(Long periodoId, Long fluxoId, UsuarioAutenticado usuario) {
		PeriodoMatricula periodo = periodo(periodoId);
		if (usuario.ehAluno()) {
			return paraAluno(periodo, fluxoId, usuario);
		}
		Fluxo fluxo = fluxoDoCurso(fluxoId, periodo);
		autorizacaoCurso.exigirGestao(periodo.getCurso().getId(), usuario);
		return resposta(periodo, fluxo, ofertaRepository.findDoPeriodoEFluxo(periodo.getId(), fluxo.getId()));
	}

	/**
	 * HU14: o aluno vê as ofertas de um período do seu curso, para um fluxo publicado (o seu ou
	 * outro, como na simulação de troca). Fora do período aberto, sem horário nem professor.
	 */
	private OfertasResposta paraAluno(PeriodoMatricula periodo, Long fluxoId, UsuarioAutenticado usuario) {
		Aluno aluno = alunoRepository.findById(usuario.id())
			.orElseThrow(() -> ApiException.naoEncontrado("Aluno não encontrado"));
		if (aluno.getFluxo() == null) {
			throw ApiException.naoEncontrado("Nenhum fluxo selecionado. Escolha o seu fluxo antes de ver as ofertas.");
		}
		if (!aluno.getFluxo().getCurso().getId().equals(periodo.getCurso().getId())) {
			throw ApiException.proibido("Acesso negado: o período é de outro curso");
		}
		Fluxo fluxo = fluxoRepository.findById(fluxoId)
			.filter(Fluxo::isPublicado)
			.orElseThrow(() -> ApiException.naoEncontrado("Fluxo não encontrado"));
		fluxoDoCurso(fluxo.getId(), periodo);
		OfertasResposta resposta = resposta(periodo, fluxo,
				ofertaRepository.findDoPeriodoEFluxo(periodo.getId(), fluxo.getId()));
		if (resposta.periodo().aberto()) {
			return resposta;
		}
		return new OfertasResposta(resposta.periodo(), resposta.fluxoId(), resposta.fluxoNome(),
				resposta.ofertas().stream().map(OfertaResposta::semHorarioNemProfessor).toList());
	}

	/** Substitui as ofertas do fluxo no período pelas enviadas. */
	@Transactional
	public OfertasResposta substituir(Long periodoId, Long fluxoId, List<OfertaRequest> pedidas,
			UsuarioAutenticado usuario) {
		PeriodoMatricula periodo = periodo(periodoId);
		Fluxo fluxo = fluxoDoCurso(fluxoId, periodo);
		autorizacaoCurso.exigirGestao(periodo.getCurso().getId(), usuario);

		Map<Long, Disciplina> doFluxo = disciplinaRepository.findByFluxoComPreRequisitos(fluxo.getId())
			.stream()
			.collect(Collectors.toMap(Disciplina::getId, Function.identity()));
		validar(pedidas, doFluxo);

		ofertaRepository.deleteAll(ofertaRepository.findDoPeriodoEFluxo(periodo.getId(), fluxo.getId()));
		ofertaRepository.flush();
		List<Oferta> novas = new ArrayList<>();
		for (OfertaRequest pedida : pedidas) {
			Oferta oferta = new Oferta(doFluxo.get(pedida.disciplinaId()), periodo, pedida.professor().trim(),
					pedida.cargaFlexivel());
			if (!pedida.cargaFlexivel()) {
				pedida.blocos().forEach(b -> oferta.adicionarBloco(b.dia(), b.horaInicio(), b.horaFim()));
			}
			novas.add(oferta);
		}
		return resposta(periodo, fluxo, ofertaRepository.saveAll(novas));
	}

	/**
	 * Todas as regras de uma vez, para a tela mostrar cada problema na sua linha:
	 * {@code ofertas[i].campo}. Qualquer problema → 422 e nada muda.
	 */
	private static void validar(List<OfertaRequest> pedidas, Map<Long, Disciplina> doFluxo) {
		List<DetalheErro> problemas = new ArrayList<>();
		Set<Long> vistas = new HashSet<>();
		for (int i = 0; i < pedidas.size(); i++) {
			OfertaRequest o = pedidas.get(i);
			String prefixo = "ofertas[" + i + "].";
			Disciplina d = doFluxo.get(o.disciplinaId());
			if (d == null) {
				problemas.add(DetalheErro.campo(prefixo + "disciplinaId", "A disciplina não é deste fluxo"));
				continue;
			}
			String rotulo = d.getCodigo() + ": ";
			if (d.getTipo() == TipoDisciplina.EXTERNA) {
				problemas.add(DetalheErro.campo(prefixo + "disciplinaId",
						rotulo + "pré-requisito externo não é ofertado por este fluxo"));
			}
			if (!vistas.add(d.getId())) {
				problemas.add(DetalheErro.campo(prefixo + "disciplinaId", rotulo + "a disciplina aparece mais de uma vez"));
			}
			if (o.professor() == null || o.professor().isBlank()) {
				problemas.add(DetalheErro.campo(prefixo + "professor", rotulo + "informe o professor ou responsável"));
			}
			else if (o.professor().trim().length() > 255) {
				problemas.add(DetalheErro.campo(prefixo + "professor", rotulo + "no máximo 255 caracteres"));
			}
			problemas.addAll(problemasDosBlocos(o, prefixo, rotulo));
		}
		if (!problemas.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,
					"A oferta só é salva quando todas as disciplinas marcadas têm horário (ou carga flexível) e responsável",
					problemas);
		}
	}

	private static List<DetalheErro> problemasDosBlocos(OfertaRequest o, String prefixo, String rotulo) {
		List<BlocoDto> blocos = o.blocos() == null ? List.of() : o.blocos();
		String campo = prefixo + "blocos";
		if (o.cargaFlexivel()) {
			return blocos.isEmpty() ? List.of()
					: List.of(DetalheErro.campo(campo, rotulo + "carga flexível não tem horário fixo"));
		}
		if (blocos.isEmpty()) {
			return List.of(DetalheErro.campo(campo, rotulo + "informe o horário ou marque carga flexível"));
		}
		List<DetalheErro> problemas = new ArrayList<>();
		Set<String> inicios = new HashSet<>();
		for (BlocoDto b : blocos) {
			if (b.dia() == null || b.horaInicio() == null || b.horaFim() == null) {
				problemas.add(DetalheErro.campo(campo, rotulo + "cada horário precisa de dia, início e fim"));
			}
			else if (!b.horaFim().isAfter(b.horaInicio())) {
				problemas.add(DetalheErro.campo(campo, rotulo + "a hora de fim precisa ser depois da de início"));
			}
			else if (!inicios.add(b.dia() + " " + b.horaInicio())) {
				problemas.add(DetalheErro.campo(campo, rotulo + "horário repetido em " + b.dia()));
			}
		}
		return problemas;
	}

	private PeriodoMatricula periodo(Long id) {
		return periodoRepository.findById(id)
			.orElseThrow(() -> ApiException.naoEncontrado("Período de matrícula não encontrado"));
	}

	/** O fluxo precisa ser do curso do período: a oferta é do curso (HU05). */
	private Fluxo fluxoDoCurso(Long fluxoId, PeriodoMatricula periodo) {
		Fluxo fluxo = fluxoRepository.findById(fluxoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Fluxo não encontrado"));
		if (!fluxo.getCurso().getId().equals(periodo.getCurso().getId())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O fluxo precisa ser do curso do período",
					List.of(DetalheErro.campo("fluxoId", "Escolha um fluxo do curso do período")));
		}
		return fluxo;
	}

	private OfertasResposta resposta(PeriodoMatricula p, Fluxo fluxo, List<Oferta> ofertas) {
		LocalDate hoje = LocalDate.now(relogio);
		PeriodoResumo periodo = new PeriodoResumo(p.getId(), p.getSemestreLetivo(), p.getDataInicio(),
				p.getDataFim(), p.abertoEm(hoje));
		List<OfertaResposta> itens = ofertas.stream()
			.sorted(Comparator.comparing((Oferta o) -> o.getDisciplina().getSemestre(),
					Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(o -> o.getDisciplina().getOrdem()))
			.map(OfertaService::resposta)
			.toList();
		return new OfertasResposta(periodo, fluxo.getId(), fluxo.getNome(), itens);
	}

	private static OfertaResposta resposta(Oferta o) {
		Disciplina d = o.getDisciplina();
		List<BlocoDto> blocos = o.getBlocos()
			.stream()
			.map(OfertaService::bloco)
			.sorted(ORDEM_BLOCOS)
			.toList();
		return new OfertaResposta(d.getId(), d.getCodigo(), d.getNome(), d.getCreditos(), d.getTipo(),
				d.getSemestre(), o.getProfessor(), o.isCargaFlexivel(), blocos);
	}

	private static BlocoDto bloco(BlocoHorario b) {
		return new BlocoDto(b.getDia(), b.getHoraInicio(), b.getHoraFim());
	}
}
