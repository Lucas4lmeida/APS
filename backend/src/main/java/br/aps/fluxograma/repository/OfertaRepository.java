package br.aps.fluxograma.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import br.aps.fluxograma.model.Oferta;

public interface OfertaRepository extends JpaRepository<Oferta, Long> {

	/** Ofertas do período para as disciplinas de um fluxo, com disciplina e blocos carregados. */
	@Query("""
			select distinct o from Oferta o
			join fetch o.disciplina d
			left join fetch o.blocos
			where o.periodo.id = :periodoId and d.fluxo.id = :fluxoId
			""")
	List<Oferta> findDoPeriodoEFluxo(Long periodoId, Long fluxoId);
}
