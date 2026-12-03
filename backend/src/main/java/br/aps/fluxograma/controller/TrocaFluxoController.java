package br.aps.fluxograma.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.TrocaFluxoDtos.SimulacaoTrocaResposta;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.TrocaFluxoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Simulação de troca de fluxo do próprio aluno (HU12). A confirmação (HU13) é a T16. */
@RestController
@Tag(name = "Troca de fluxo", description = "HU12, HU13")
public class TrocaFluxoController {

	private final TrocaFluxoService trocaFluxoService;

	public TrocaFluxoController(TrocaFluxoService trocaFluxoService) {
		this.trocaFluxoService = trocaFluxoService;
	}

	@GetMapping("/alunos/{id}/fluxos/{fluxoId}/simulacao")
	@Operation(summary = "Simular a troca: aproveitadas por equivalência, obrigatórias pendentes e cursadas sem "
			+ "equivalência, com o progresso no fluxo simulado. Não altera o fluxo do aluno")
	public SimulacaoTrocaResposta simular(@PathVariable Long id, @PathVariable Long fluxoId,
			@AuthenticationPrincipal Jwt jwt) {
		UsuarioAutenticado.de(jwt).exigirProprioAluno(id);
		return trocaFluxoService.simular(id, fluxoId);
	}
}
