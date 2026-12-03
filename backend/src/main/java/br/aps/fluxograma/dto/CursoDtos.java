package br.aps.fluxograma.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cadastro de cursos e coordenadores pelo admin institucional (HU01). */
public final class CursoDtos {

	private CursoDtos() {
	}

	/** Usado para criar e para editar (PUT substitui código e nome). */
	public record CursoRequest(
			@NotBlank(message = "Informe o código do curso")
			@Size(max = 20, message = "O código tem no máximo 20 caracteres") String codigo,
			@NotBlank(message = "Informe o nome do curso") @Size(max = 255) String nome) {
	}

	/** Mesmas regras de nome, e-mail e senha do cadastro do aluno (HU22). */
	public record CoordenadorRequest(
			@NotBlank(message = "Informe o nome") @Size(max = 255) String nome,
			@NotBlank(message = "Informe o e-mail") @Email(message = "E-mail inválido") @Size(max = 255) String email,
			@NotBlank(message = "Informe a senha inicial")
			@Size(min = 8, max = 100, message = "A senha precisa ter entre 8 e 100 caracteres") String senha) {
	}

	public record CoordenadorResposta(Long id, String nome, String email, Long cursoId) {
	}
}
