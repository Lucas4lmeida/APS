package br.aps.fluxograma.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.Equivalencia;
import br.aps.fluxograma.model.EquivalenciaId;

/** Equivalências (HU04). Como a relação é simétrica, toda consulta olha as duas ordens do par. */
public interface EquivalenciaRepository extends JpaRepository<Equivalencia, EquivalenciaId> {

	@Query("""
			select e from Equivalencia e
			where (e.disciplina.id = :a and e.equivalente.id = :b) or (e.disciplina.id = :b and e.equivalente.id = :a)
			""")
	Optional<Equivalencia> findPar(Long a, Long b);

	/** Equivalências de uma disciplina, com as duas pontas e os fluxos carregados. */
	@Query("""
			select e from Equivalencia e
			join fetch e.disciplina d join fetch d.fluxo
			join fetch e.equivalente q join fetch q.fluxo
			where d.id = :disciplinaId or q.id = :disciplinaId
			""")
	List<Equivalencia> findDaDisciplina(Long disciplinaId);

	/** Equivalências entre dois fluxos (para a tela da coordenação e a simulação de troca, HU12). */
	@Query("""
			select e from Equivalencia e
			join fetch e.disciplina d join fetch d.fluxo
			join fetch e.equivalente q join fetch q.fluxo
			where (d.fluxo.id = :fluxoA and q.fluxo.id = :fluxoB) or (d.fluxo.id = :fluxoB and q.fluxo.id = :fluxoA)
			""")
	List<Equivalencia> findEntreFluxos(Long fluxoA, Long fluxoB);
}
