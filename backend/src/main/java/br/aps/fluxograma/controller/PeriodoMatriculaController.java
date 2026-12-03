package br.aps.fluxograma.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.PeriodoDtos.PeriodoRequest;
import br.aps.fluxograma.dto.PeriodoDtos.PeriodoResposta;
import br.aps.fluxograma.service.PeriodoMatriculaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@Tag(name = "Períodos de matrícula", description = "HU02, HU14")
public class PeriodoMatriculaController {

	private final PeriodoMatriculaService periodoService;

	public PeriodoMatriculaController(PeriodoMatriculaService periodoService) {
		this.periodoService = periodoService;
	}

	@GetMapping("/cursos/{id}/periodos-matricula")
	@Operation(summary = "Listar períodos do curso (?aberto=true devolve só o aberto hoje, se houver)")
	public List<PeriodoResposta> listar(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean aberto) {
		return periodoService.listar(id, aberto);
	}

	@PostMapping("/cursos/{id}/periodos-matricula")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Definir período (409 se sobrepuser outro ou repetir o semestre letivo)")
	public PeriodoResposta criar(@PathVariable Long id, @Valid @RequestBody PeriodoRequest requisicao) {
		return periodoService.criar(id, requisicao);
	}

	@PutMapping("/periodos-matricula/{id}")
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Corrigir período")
	public PeriodoResposta atualizar(@PathVariable Long id, @Valid @RequestBody PeriodoRequest requisicao) {
		return periodoService.atualizar(id, requisicao);
	}

	@DeleteMapping("/periodos-matricula/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Remover período")
	public void remover(@PathVariable Long id) {
		periodoService.remover(id);
	}
}
