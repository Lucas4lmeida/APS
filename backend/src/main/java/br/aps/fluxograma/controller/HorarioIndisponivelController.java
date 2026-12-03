package br.aps.fluxograma.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.HorarioDtos.HorarioRequest;
import br.aps.fluxograma.dto.HorarioDtos.HorarioResposta;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.HorarioIndisponivelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@PreAuthorize("hasRole('ALUNO')")
@Tag(name = "Horários indisponíveis", description = "HU17")
public class HorarioIndisponivelController {

	private final HorarioIndisponivelService horarioService;

	public HorarioIndisponivelController(HorarioIndisponivelService horarioService) {
		this.horarioService = horarioService;
	}

	@GetMapping("/alunos/{id}/horarios-indisponiveis")
	@Operation(summary = "Listar os horários indisponíveis do aluno")
	public List<HorarioResposta> listar(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		UsuarioAutenticado.de(jwt).exigirProprioAluno(id);
		return horarioService.listar(id);
	}

	@PostMapping("/alunos/{id}/horarios-indisponiveis")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Cadastrar horário indisponível (409 se repetir dia e hora de início)")
	public HorarioResposta cadastrar(@PathVariable Long id, @Valid @RequestBody HorarioRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		UsuarioAutenticado.de(jwt).exigirProprioAluno(id);
		return horarioService.cadastrar(id, requisicao);
	}

	@PutMapping("/horarios-indisponiveis/{id}")
	@Operation(summary = "Editar horário indisponível")
	public HorarioResposta atualizar(@PathVariable Long id, @Valid @RequestBody HorarioRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return horarioService.atualizar(id, requisicao, UsuarioAutenticado.de(jwt));
	}

	@DeleteMapping("/horarios-indisponiveis/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Remover horário indisponível")
	public void remover(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		horarioService.remover(id, UsuarioAutenticado.de(jwt));
	}
}
