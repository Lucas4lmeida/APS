package br.aps.fluxograma.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.PeriodoDtos.PeriodoRequest;
import br.aps.fluxograma.dto.PeriodoDtos.PeriodoResposta;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.PeriodoMatricula;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.PeriodoMatriculaRepository;

/** HU02: o admin define, corrige e remove períodos de matrícula de cada curso. */
@Service
public class PeriodoMatriculaService {

	private static final long NENHUM = 0L;

	private final PeriodoMatriculaRepository periodoRepository;

	private final CursoRepository cursoRepository;

	private final Clock relogio;

	public PeriodoMatriculaService(PeriodoMatriculaRepository periodoRepository, CursoRepository cursoRepository,
			Clock relogio) {
		this.periodoRepository = periodoRepository;
		this.cursoRepository = cursoRepository;
		this.relogio = relogio;
	}

	/** Do mais recente para o mais antigo; com {@code somenteAberto}, só o aberto hoje (se houver). */
	@Transactional(readOnly = true)
	public List<PeriodoResposta> listar(Long cursoId, boolean somenteAberto) {
		curso(cursoId);
		LocalDate hoje = hoje();
		return periodoRepository.findByCursoIdOrderByDataInicioDesc(cursoId)
			.stream()
			.filter(p -> !somenteAberto || p.abertoEm(hoje))
			.map(p -> resposta(p, hoje))
			.toList();
	}

	@Transactional
	public PeriodoResposta criar(Long cursoId, PeriodoRequest requisicao) {
		Curso curso = curso(cursoId);
		validar(cursoId, requisicao, NENHUM);
		PeriodoMatricula periodo = periodoRepository.save(new PeriodoMatricula(curso, requisicao.semestreLetivo(),
				requisicao.dataInicio(), requisicao.dataFim()));
		return resposta(periodo, hoje());
	}

	@Transactional
	public PeriodoResposta atualizar(Long id, PeriodoRequest requisicao) {
		PeriodoMatricula periodo = periodo(id);
		validar(periodo.getCurso().getId(), requisicao, id);
		periodo.alterar(requisicao.semestreLetivo(), requisicao.dataInicio(), requisicao.dataFim());
		return resposta(periodo, hoje());
	}

	@Transactional
	public void remover(Long id) {
		periodoRepository.delete(periodo(id));
	}

	private void validar(Long cursoId, PeriodoRequest r, long excetoId) {
		if (r.dataFim().isBefore(r.dataInicio())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dados inválidos",
					List.of(DetalheErro.campo("dataFim", "A data de fim não pode ser antes da data de início")));
		}
		if (periodoRepository.existeSemestre(cursoId, r.semestreLetivo(), excetoId)) {
			throw ApiException.conflito("Já existe um período de matrícula para " + r.semestreLetivo() + " neste curso",
					List.of(DetalheErro.campo("semestreLetivo", "Semestre letivo já cadastrado")));
		}
		List<PeriodoMatricula> sobrepostos = periodoRepository.sobrepostos(cursoId, r.dataInicio(), r.dataFim(),
				excetoId);
		if (!sobrepostos.isEmpty()) {
			PeriodoMatricula outro = sobrepostos.get(0);
			throw ApiException.conflito("As datas se sobrepõem ao período de " + outro.getSemestreLetivo() + " ("
					+ outro.getDataInicio() + " a " + outro.getDataFim() + ")",
					List.of(DetalheErro.campo("dataInicio", "Período sobreposto a " + outro.getSemestreLetivo())));
		}
	}

	private Curso curso(Long id) {
		return cursoRepository.findById(id).orElseThrow(() -> ApiException.naoEncontrado("Curso não encontrado"));
	}

	private PeriodoMatricula periodo(Long id) {
		return periodoRepository.findById(id)
			.orElseThrow(() -> ApiException.naoEncontrado("Período de matrícula não encontrado"));
	}

	private LocalDate hoje() {
		return LocalDate.now(relogio);
	}

	private static PeriodoResposta resposta(PeriodoMatricula p, LocalDate hoje) {
		return new PeriodoResposta(p.getId(), p.getCurso().getId(), p.getSemestreLetivo(), p.getDataInicio(),
				p.getDataFim(), p.abertoEm(hoje));
	}
}
