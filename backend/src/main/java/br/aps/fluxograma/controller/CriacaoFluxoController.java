package br.aps.fluxograma.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import br.aps.fluxograma.dto.CriacaoFluxoDtos.ImportacaoRequest;
import br.aps.fluxograma.dto.CriacaoFluxoDtos.NovoFluxoRequest;
import br.aps.fluxograma.dto.CriacaoFluxoDtos.PreviaImportacao;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.security.UsuarioAutenticado;
import br.aps.fluxograma.service.CriacaoFluxoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Criação de fluxo pela coordenação do curso ou pelo admin institucional (403 em outro curso). */
@RestController
@RequestMapping("/cursos/{cursoId}/fluxos")
@PreAuthorize("hasAnyRole('COORDENADOR', 'ADMIN_INSTITUCIONAL')")
@Tag(name = "Fluxos (coordenação)", description = "HU03")
public class CriacaoFluxoController {

	private final CriacaoFluxoService criacaoFluxoService;

	public CriacaoFluxoController(CriacaoFluxoService criacaoFluxoService) {
		this.criacaoFluxoService = criacaoFluxoService;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Criar rascunho do zero ou duplicando um fluxo do curso (baseFluxoId); 409 se o nome já existe")
	public FluxoDetalhe criar(@PathVariable Long cursoId, @Valid @RequestBody NovoFluxoRequest requisicao,
			@AuthenticationPrincipal Jwt jwt) {
		return criacaoFluxoService.criar(cursoId, requisicao, UsuarioAutenticado.de(jwt));
	}

	@PostMapping(path = "/importacao", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Criar rascunho a partir do CSV (multipart: arquivo, nome, vigenciaInicio, creditosOptativosExigidos e "
			+ "quantidadeSemestres opcional). Erro de formato → 422 e nada é criado")
	public FluxoDetalhe importar(@PathVariable Long cursoId, @Valid @ModelAttribute ImportacaoRequest requisicao,
			@RequestPart("arquivo") MultipartFile arquivo, @AuthenticationPrincipal Jwt jwt) {
		return criacaoFluxoService.importar(cursoId, requisicao, arquivo, UsuarioAutenticado.de(jwt));
	}

	@PostMapping(path = "/importacao/validacao", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Validar o CSV sem gravar: pré-visualização, linhas válidas, erros e avisos com linha e campo")
	public PreviaImportacao validarCsv(@PathVariable Long cursoId, @RequestPart("arquivo") MultipartFile arquivo,
			@AuthenticationPrincipal Jwt jwt) {
		return criacaoFluxoService.validarCsv(cursoId, arquivo, UsuarioAutenticado.de(jwt));
	}
}
