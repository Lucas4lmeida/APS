package br.aps.fluxograma.service;

import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.HorarioDtos.HorarioRequest;
import br.aps.fluxograma.dto.HorarioDtos.HorarioResposta;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Aluno;
import br.aps.fluxograma.model.HorarioIndisponivel;
import br.aps.fluxograma.repository.AlunoRepository;
import br.aps.fluxograma.repository.HorarioIndisponivelRepository;
import br.aps.fluxograma.security.UsuarioAutenticado;

/** HU17: o aluno cadastra, edita e remove os horários em que não pode ter aula. */
@Service
public class HorarioIndisponivelService {

	private static final long NENHUM = 0L;

	private final HorarioIndisponivelRepository horarioRepository;

	private final AlunoRepository alunoRepository;

	public HorarioIndisponivelService(HorarioIndisponivelRepository horarioRepository,
			AlunoRepository alunoRepository) {
		this.horarioRepository = horarioRepository;
		this.alunoRepository = alunoRepository;
	}

	/** Por dia da semana (SEG a DOM) e hora de início. */
	@Transactional(readOnly = true)
	public List<HorarioResposta> listar(Long alunoId) {
		// Pela ordem do enum (no banco o dia é texto, e a ordem alfabética poria DOM antes de SEG)
		return horarioRepository.findByAlunoId(alunoId)
			.stream()
			.sorted(Comparator.comparing(HorarioIndisponivel::getDia).thenComparing(HorarioIndisponivel::getHoraInicio))
			.map(HorarioIndisponivelService::resposta)
			.toList();
	}

	@Transactional
	public HorarioResposta cadastrar(Long alunoId, HorarioRequest requisicao) {
		Aluno aluno = alunoRepository.findById(alunoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Aluno não encontrado"));
		validar(alunoId, requisicao, NENHUM);
		return resposta(horarioRepository.save(new HorarioIndisponivel(aluno, requisicao.dia(),
				requisicao.horaInicio(), requisicao.horaFim())));
	}

	@Transactional
	public HorarioResposta atualizar(Long id, HorarioRequest requisicao, UsuarioAutenticado usuario) {
		HorarioIndisponivel horario = doAluno(id, usuario);
		validar(horario.getAluno().getId(), requisicao, id);
		horario.alterar(requisicao.dia(), requisicao.horaInicio(), requisicao.horaFim());
		return resposta(horario);
	}

	@Transactional
	public void remover(Long id, UsuarioAutenticado usuario) {
		horarioRepository.delete(doAluno(id, usuario));
	}

	private HorarioIndisponivel doAluno(Long id, UsuarioAutenticado usuario) {
		HorarioIndisponivel horario = horarioRepository.findById(id)
			.orElseThrow(() -> ApiException.naoEncontrado("Horário indisponível não encontrado"));
		usuario.exigirProprioAluno(horario.getAluno().getId());
		return horario;
	}

	private void validar(Long alunoId, HorarioRequest r, long excetoId) {
		if (!r.horaFim().isAfter(r.horaInicio())) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Dados inválidos",
					List.of(DetalheErro.campo("horaFim", "A hora de fim precisa ser depois da hora de início")));
		}
		// Único por (aluno, dia, hora de início), como na arquitetura (seção 3.2)
		if (horarioRepository.existeBloco(alunoId, r.dia(), r.horaInicio(), excetoId)) {
			throw ApiException.conflito("Já existe um horário indisponível em " + r.dia() + " às " + r.horaInicio(),
					List.of(DetalheErro.campo("horaInicio", "Horário já cadastrado")));
		}
	}

	private static HorarioResposta resposta(HorarioIndisponivel h) {
		return new HorarioResposta(h.getId(), h.getDia(), h.getHoraInicio(), h.getHoraFim());
	}
}
