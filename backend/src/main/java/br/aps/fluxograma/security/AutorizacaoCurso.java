package br.aps.fluxograma.security;

import org.springframework.stereotype.Component;

import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.repository.CoordenadorRepository;

/**
 * Posse do curso (HU01): o coordenador só altera fluxos, equivalências e ofertas do curso ao
 * qual está vinculado; o admin institucional, de qualquer curso.
 */
@Component
public class AutorizacaoCurso {

	private final CoordenadorRepository coordenadorRepository;

	public AutorizacaoCurso(CoordenadorRepository coordenadorRepository) {
		this.coordenadorRepository = coordenadorRepository;
	}

	/** 403 para aluno e para coordenador de outro curso. */
	public void exigirGestao(Long cursoId, UsuarioAutenticado usuario) {
		boolean pode = switch (usuario.papel()) {
			case ADMIN_INSTITUCIONAL -> true;
			case COORDENADOR -> coordenadorRepository.findCursoIdByCoordenadorId(usuario.id())
				.map(cursoId::equals)
				.orElse(false);
			case ALUNO -> false;
		};
		if (!pode) {
			throw ApiException.proibido("Acesso negado: o coordenador só altera o curso ao qual está vinculado");
		}
	}
}
