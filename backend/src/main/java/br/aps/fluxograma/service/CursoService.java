package br.aps.fluxograma.service;

import java.util.List;
import java.util.Locale;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.aps.fluxograma.dto.CursoDtos.CoordenadorRequest;
import br.aps.fluxograma.dto.CursoDtos.CoordenadorResposta;
import br.aps.fluxograma.dto.CursoDtos.CursoRequest;
import br.aps.fluxograma.dto.FluxoDtos.CursoResposta;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Coordenador;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.repository.CoordenadorRepository;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.UsuarioRepository;

/** HU01: o admin institucional cadastra cursos e os coordenadores de cada um. */
@Service
public class CursoService {

	private static final long NENHUM = 0L;

	private final CursoRepository cursoRepository;

	private final CoordenadorRepository coordenadorRepository;

	private final FluxoRepository fluxoRepository;

	private final UsuarioRepository usuarioRepository;

	private final PasswordEncoder codificador;

	private final MapeadorFluxo mapeador;

	public CursoService(CursoRepository cursoRepository, CoordenadorRepository coordenadorRepository,
			FluxoRepository fluxoRepository, UsuarioRepository usuarioRepository, PasswordEncoder codificador,
			MapeadorFluxo mapeador) {
		this.cursoRepository = cursoRepository;
		this.coordenadorRepository = coordenadorRepository;
		this.fluxoRepository = fluxoRepository;
		this.usuarioRepository = usuarioRepository;
		this.codificador = codificador;
		this.mapeador = mapeador;
	}

	@Transactional
	public CursoResposta criar(CursoRequest requisicao) {
		String codigo = requisicao.codigo().trim();
		exigirCodigoLivre(codigo, NENHUM);
		return mapeador.curso(cursoRepository.save(new Curso(codigo, requisicao.nome().trim())));
	}

	@Transactional
	public CursoResposta atualizar(Long id, CursoRequest requisicao) {
		Curso curso = curso(id);
		String codigo = requisicao.codigo().trim();
		exigirCodigoLivre(codigo, id);
		curso.alterar(codigo, requisicao.nome().trim());
		return mapeador.curso(curso);
	}

	/** Só remove curso sem fluxos e sem coordenadores, para não apagar dados de outros usuários junto. */
	@Transactional
	public void remover(Long id) {
		Curso curso = curso(id);
		if (fluxoRepository.existsByCursoId(id) || coordenadorRepository.existsByCursoId(id)) {
			throw ApiException.conflito("O curso tem fluxos ou coordenadores cadastrados e não pode ser removido");
		}
		cursoRepository.delete(curso);
	}

	@Transactional(readOnly = true)
	public List<CoordenadorResposta> coordenadores(Long cursoId) {
		curso(cursoId);
		return coordenadorRepository.findByCursoIdOrderByNomeAsc(cursoId).stream().map(CursoService::resposta).toList();
	}

	/** O usuário coordenador já nasce vinculado ao curso. */
	@Transactional
	public CoordenadorResposta cadastrarCoordenador(Long cursoId, CoordenadorRequest requisicao) {
		Curso curso = curso(cursoId);
		String email = requisicao.email().trim().toLowerCase(Locale.ROOT);
		if (usuarioRepository.existsByEmailIgnoreCase(email)) {
			throw ApiException.conflito("E-mail já está em uso",
					List.of(DetalheErro.campo("email", "E-mail já está em uso")));
		}
		Coordenador coordenador = coordenadorRepository.save(new Coordenador(email, requisicao.nome().trim(),
				codificador.encode(requisicao.senha()), curso));
		return resposta(coordenador);
	}

	private void exigirCodigoLivre(String codigo, long excetoId) {
		if (cursoRepository.existeCodigo(codigo, excetoId)) {
			throw ApiException.conflito("Já existe um curso com o código " + codigo,
					List.of(DetalheErro.campo("codigo", "Código já está em uso")));
		}
	}

	private Curso curso(Long id) {
		return cursoRepository.findById(id).orElseThrow(() -> ApiException.naoEncontrado("Curso não encontrado"));
	}

	private static CoordenadorResposta resposta(Coordenador c) {
		return new CoordenadorResposta(c.getId(), c.getNome(), c.getEmail(), c.getCurso().getId());
	}
}
