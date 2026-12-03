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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.aps.fluxograma.dto.CursoDtos.CoordenadorRequest;
import br.aps.fluxograma.dto.CursoDtos.CoordenadorResposta;
import br.aps.fluxograma.dto.CursoDtos.CursoRequest;
import br.aps.fluxograma.dto.FluxoDtos.CursoResposta;
import br.aps.fluxograma.dto.FluxoDtos.FluxoResumo;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.CursoService;
import br.aps.fluxograma.service.FluxoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/cursos")
@Tag(name = "Cursos e fluxos", description = "HU01, HU06")
public class CursoController {

	private final FluxoService fluxoService;

	private final CursoService cursoService;

	public CursoController(FluxoService fluxoService, CursoService cursoService) {
		this.fluxoService = fluxoService;
		this.cursoService = cursoService;
	}

	@GetMapping
	@Operation(summary = "Listar cursos")
	public List<CursoResposta> listar() {
		return fluxoService.listarCursos();
	}

	@GetMapping("/{id}/fluxos")
	@Operation(summary = "Listar fluxos do curso com o rótulo calculado (aluno não vê rascunhos)")
	public List<FluxoResumo> fluxos(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return fluxoService.listarFluxos(id, UsuarioAutenticado.de(jwt));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Cadastrar curso (409 se o código já existir)")
	public CursoResposta criar(@Valid @RequestBody CursoRequest requisicao) {
		return cursoService.criar(requisicao);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Editar código e nome do curso")
	public CursoResposta atualizar(@PathVariable Long id, @Valid @RequestBody CursoRequest requisicao) {
		return cursoService.atualizar(id, requisicao);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Remover curso (409 se tiver fluxos ou coordenadores)")
	public void remover(@PathVariable Long id) {
		cursoService.remover(id);
	}

	@GetMapping("/{id}/coordenadores")
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Listar coordenadores do curso")
	public List<CoordenadorResposta> coordenadores(@PathVariable Long id) {
		return cursoService.coordenadores(id);
	}

	@PostMapping("/{id}/coordenadores")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('ADMIN_INSTITUCIONAL')")
	@Operation(summary = "Cadastrar coordenador já vinculado ao curso (409 se o e-mail estiver em uso)")
	public CoordenadorResposta cadastrarCoordenador(@PathVariable Long id,
			@Valid @RequestBody CoordenadorRequest requisicao) {
		return cursoService.cadastrarCoordenador(id, requisicao);
	}
}
