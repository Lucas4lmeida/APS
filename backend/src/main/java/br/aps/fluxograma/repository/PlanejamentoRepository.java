package br.aps.fluxograma.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.Planejamento;

public interface PlanejamentoRepository extends JpaRepository<Planejamento, Long> {

	/** Planejamentos do aluno: o principal primeiro, depois os editados mais recentemente. */
	@Query("""
			select p from Planejamento p join fetch p.fluxo
			where p.aluno.id = :alunoId
			order by p.principal desc, p.atualizadoEm desc, p.id desc
			""")
	List<Planejamento> findDoAluno(Long alunoId);

	@Query("""
			select count(p) > 0 from Planejamento p
			where p.aluno.id = :alunoId and lower(p.nome) = lower(:nome) and p.id <> :excetoId
			""")
	boolean existeNome(Long alunoId, String nome, Long excetoId);

	boolean existsByAlunoIdAndPrincipalTrue(Long alunoId);

	/** Tira o principal dos outros planejamentos do aluno, antes de marcar um novo. */
	@Modifying(flushAutomatically = true)
	@Query("update Planejamento p set p.principal = false where p.aluno.id = :alunoId and p.principal = true and p.id <> :excetoId")
	int desmarcarPrincipal(Long alunoId, Long excetoId);

	Optional<Planejamento> findFirstByAlunoIdOrderByAtualizadoEmDescIdDesc(Long alunoId);
}
