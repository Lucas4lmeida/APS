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

import br.aps.fluxograma.dto.EditorFluxoDtos.DadosFluxoRequest;
import br.aps.fluxograma.dto.EditorFluxoDtos.DisciplinaRequest;
import br.aps.fluxograma.dto.EditorFluxoDtos.SemestreRequest;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.model.regras.AvisosFluxo.Aviso;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.EditorFluxoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * Editor de fluxo (HU20) pela coordenação do curso ou pelo admin (403 nos outros cursos). As
 * alterações devolvem o fluxo completo, no formato de GET /fluxos/{id}.
 */
@RestController
@PreAuthorize("hasAnyRole('COORDENADOR', 'ADMIN_INSTITUCIONAL')")
@Tag(name = "Editor de fluxo (coordenação)", description = "HU03, HU20")
public class EditorFluxoController {

	private final EditorFluxoService editor;

	public EditorFluxoController(EditorFluxoService editor) {
		this.editor = editor;
	}

	@PutMapping("/fluxos/{id}")
	@Operation(summary = "Alterar nome, vigência e créditos optativos exigidos (409 se o nome já existe)")
	public FluxoDetalhe alterarDados(@PathVariable Long id, @Valid @RequestBody DadosFluxoRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return editor.alterarDados(id, requisicao, UsuarioAutenticado.de(jwt));
	}

	@DeleteMapping("/fluxos/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Remover fluxo que nenhum aluno segue, planeja ou marcou (409 nos outros casos)")
	public void remover(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		editor.remover(id, UsuarioAutenticado.de(jwt));
	}

	@GetMapping("/fluxos/{id}/avisos")
	@Operation(summary = "Avisos que impedem a publicação")
	public List<Aviso> avisos(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return editor.avisos(id, UsuarioAutenticado.de(jwt));
	}

	@PostMapping("/fluxos/{id}/publicacao")
	@Operation(summary = "Publicar (visível para os alunos); 409 se houver avisos")
	public FluxoDetalhe publicar(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return editor.publicar(id, UsuarioAutenticado.de(jwt));
	}

	@PostMapping("/fluxos/{id}/semestres")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Adicionar semestre no fim")
	public FluxoDetalhe adicionarSemestre(@PathVariable Long id, @Valid @RequestBody(required = false)
			SemestreRequest requisicao, @AuthenticationPrincipal Jwt jwt) {
		return editor.adicionarSemestre(id, requisicao == null ? null : requisicao.titulo(), UsuarioAutenticado.de(jwt));
	}

	@PutMapping("/fluxos/{id}/semestres/{numero}")
	@Operation(summary = "Renomear semestre (título vazio tira o título)")
	public FluxoDetalhe renomearSemestre(@PathVariable Long id, @PathVariable int numero,
			@Valid @RequestBody SemestreRequest requisicao, @AuthenticationPrincipal Jwt jwt) {
		return editor.renomearSemestre(id, numero, requisicao.titulo(), UsuarioAutenticado.de(jwt));
	}

	@DeleteMapping("/fluxos/{id}/semestres/{numero}")
	@Operation(summary = "Remover semestre vazio (409 se tiver disciplinas); os seguintes sobem um número")
	public FluxoDetalhe removerSemestre(@PathVariable Long id, @PathVariable int numero,
			@AuthenticationPrincipal Jwt jwt) {
		return editor.removerSemestre(id, numero, UsuarioAutenticado.de(jwt));
	}

	@PostMapping("/fluxos/{id}/disciplinas")
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Adicionar disciplina (409 se o código já existe no fluxo)")
	public FluxoDetalhe adicionarDisciplina(@PathVariable Long id, @Valid @RequestBody DisciplinaRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return editor.adicionarDisciplina(id, requisicao, UsuarioAutenticado.de(jwt));
	}

	@PutMapping("/disciplinas/{id}")
	@Operation(summary = "Editar disciplina: dados, semestre e posição (mover), tipo e pré-requisitos")
	public FluxoDetalhe editarDisciplina(@PathVariable Long id, @Valid @RequestBody DisciplinaRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return editor.editarDisciplina(id, requisicao, UsuarioAutenticado.de(jwt));
	}

	@DeleteMapping("/disciplinas/{id}")
	@Operation(summary = "Remover disciplina (409 se algum aluno já a marcou)")
	public FluxoDetalhe removerDisciplina(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return editor.removerDisciplina(id, UsuarioAutenticado.de(jwt));
	}

	@PostMapping("/disciplinas/{id}/restauracao")
	@Operation(summary = "Desfazer a remoção da disciplina, com as ligações apagadas junto (Descartar alterações)")
	public FluxoDetalhe restaurarDisciplina(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
		return editor.restaurarDisciplina(id, UsuarioAutenticado.de(jwt));
	}
}
