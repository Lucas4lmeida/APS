package br.aps.fluxograma.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.PeriodoMatricula;

public interface PeriodoMatriculaRepository extends JpaRepository<PeriodoMatricula, Long> {

	List<PeriodoMatricula> findByCursoIdOrderByDataInicioDesc(Long cursoId);

	/** Último período do curso já iniciado em {@code hoje}; se houver um aberto, é ele. */
	Optional<PeriodoMatricula> findFirstByCursoIdAndDataInicioLessThanEqualOrderByDataInicioDesc(Long cursoId,
			LocalDate hoje);

	/** O período aberto em {@code hoje} ou, se não houver, o próximo a abrir. */
	Optional<PeriodoMatricula> findFirstByCursoIdAndDataFimGreaterThanEqualOrderByDataInicioAsc(Long cursoId,
			LocalDate hoje);

	Optional<PeriodoMatricula> findFirstByCursoIdOrderByDataInicioDesc(Long cursoId);

	@Query("""
			select count(p) > 0 from PeriodoMatricula p
			where p.curso.id = :cursoId and p.semestreLetivo = :semestreLetivo and p.id <> :excetoId
			""")
	boolean existeSemestre(Long cursoId, String semestreLetivo, Long excetoId);

	/** Períodos do curso que têm algum dia em comum com [inicio, fim]. */
	@Query("""
			select p from PeriodoMatricula p
			where p.curso.id = :cursoId and p.dataInicio <= :fim and p.dataFim >= :inicio and p.id <> :excetoId
			order by p.dataInicio
			""")
	List<PeriodoMatricula> sobrepostos(Long cursoId, LocalDate inicio, LocalDate fim, Long excetoId);
}
