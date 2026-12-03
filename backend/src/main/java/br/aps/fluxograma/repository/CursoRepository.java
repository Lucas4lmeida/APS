package br.aps.fluxograma.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.Curso;

public interface CursoRepository extends JpaRepository<Curso, Long> {

	Optional<Curso> findByCodigo(String codigo);

	List<Curso> findAllByOrderByNomeAsc();

	@Query("select count(c) > 0 from Curso c where c.codigo = :codigo and c.id <> :excetoId")
	boolean existeCodigo(String codigo, Long excetoId);
}
