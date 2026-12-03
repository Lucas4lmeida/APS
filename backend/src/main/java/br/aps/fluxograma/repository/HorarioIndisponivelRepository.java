package br.aps.fluxograma.repository;

import java.time.LocalTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.DiaSemana;
import br.aps.fluxograma.model.HorarioIndisponivel;

public interface HorarioIndisponivelRepository extends JpaRepository<HorarioIndisponivel, Long> {

	List<HorarioIndisponivel> findByAlunoId(Long alunoId);

	@Query("""
			select count(h) > 0 from HorarioIndisponivel h
			where h.aluno.id = :alunoId and h.dia = :dia and h.horaInicio = :horaInicio and h.id <> :excetoId
			""")
	boolean existeBloco(Long alunoId, DiaSemana dia, LocalTime horaInicio, Long excetoId);
}
