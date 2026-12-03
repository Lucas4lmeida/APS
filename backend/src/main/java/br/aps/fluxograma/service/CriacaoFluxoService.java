package br.aps.fluxograma.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import br.aps.fluxograma.dto.CriacaoFluxoDtos.ImportacaoRequest;
import br.aps.fluxograma.dto.CriacaoFluxoDtos.LinhaPrevia;
import br.aps.fluxograma.dto.CriacaoFluxoDtos.NovoFluxoRequest;
import br.aps.fluxograma.dto.CriacaoFluxoDtos.PreviaImportacao;
import br.aps.fluxograma.dto.FluxoDtos.FluxoDetalhe;
import br.aps.fluxograma.erro.ApiException;
import br.aps.fluxograma.erro.DetalheErro;
import br.aps.fluxograma.model.Curso;
import br.aps.fluxograma.model.Disciplina;
import br.aps.fluxograma.model.Fluxo;
import br.aps.fluxograma.model.SemestreFluxo;
import br.aps.fluxograma.model.StatusFluxo;
import br.aps.fluxograma.repository.CursoRepository;
import br.aps.fluxograma.repository.DisciplinaRepository;
import br.aps.fluxograma.repository.FluxoRepository;
import br.aps.fluxograma.repository.SemestreFluxoRepository;
import br.aps.fluxograma.security.AutorizacaoCurso;
import br.aps.fluxograma.security.UsuarioAutenticado;

/**
 * Criação de fluxo pela coordenação do curso (HU03). Todo fluxo nasce como rascunho, visível só
 * para a coordenação e o admin até ser publicado no editor (HU20).
 */
@Service
public class CriacaoFluxoService {

	/** Mesmo limite de spring.servlet.multipart.max-file-size, conferido também aqui. */
	static final long TAMANHO_MAXIMO_CSV = 5L * 1024 * 1024;

	private final CursoRepository cursoRepository;

	private final FluxoRepository fluxoRepository;

	private final SemestreFluxoRepository semestreRepository;

	private final DisciplinaRepository disciplinaRepository;

	private final FluxoService fluxoService;

	private final MapeadorFluxo mapeador;

	private final AutorizacaoCurso autorizacaoCurso;

	private final ImportacaoFluxoService importacao;

	public CriacaoFluxoService(CursoRepository cursoRepository, FluxoRepository fluxoRepository,
			SemestreFluxoRepository semestreRepository, DisciplinaRepository disciplinaRepository,
			FluxoService fluxoService, MapeadorFluxo mapeador, AutorizacaoCurso autorizacaoCurso,
			ImportacaoFluxoService importacao) {
		this.cursoRepository = cursoRepository;
		this.fluxoRepository = fluxoRepository;
		this.semestreRepository = semestreRepository;
		this.disciplinaRepository = disciplinaRepository;
		this.fluxoService = fluxoService;
		this.mapeador = mapeador;
		this.autorizacaoCurso = autorizacaoCurso;
		this.importacao = importacao;
	}

	/** Do zero (semestres vazios) ou duplicando um fluxo do mesmo curso. */
	@Transactional
	public FluxoDetalhe criar(Long cursoId, NovoFluxoRequest requisicao, UsuarioAutenticado usuario) {
		Curso curso = cursoGerido(cursoId, usuario);
		String nome = requisicao.nome().trim();
		exigirNomeLivre(curso, nome);

		Fluxo fluxo;
		if (requisicao.baseFluxoId() == null) {
			fluxo = novoRascunho(curso, nome, requisicao);
			criarSemestres(fluxo, 1, requisicao.quantidadeSemestres(), Map.of());
		}
		else {
			FluxoCarregado base = fluxoService.carregar(requisicao.baseFluxoId());
			if (!base.fluxo().getCurso().getId().equals(curso.getId())) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O fluxo base precisa ser do mesmo curso",
						List.of(DetalheErro.campo("baseFluxoId", "Escolha um fluxo deste curso")));
			}
			fluxo = novoRascunho(curso, nome, requisicao);
			fluxo.duplicadoDe(base.fluxo());
			duplicar(base, fluxo, requisicao.quantidadeSemestres());
		}
		return detalhe(fluxo.getId());
	}

	/**
	 * Cria o rascunho a partir do CSV. Erro de formato → 422 com linha e campo, e nada é criado;
	 * pré-requisito que não está no arquivo vira disciplina externa pendente (aviso no editor).
	 */
	@Transactional
	public FluxoDetalhe importar(Long cursoId, ImportacaoRequest requisicao, MultipartFile arquivo,
			UsuarioAutenticado usuario) {
		Curso curso = cursoGerido(cursoId, usuario);
		String nome = requisicao.nome().trim();
		exigirNomeLivre(curso, nome);
		LeitorCsvFluxo.Resultado csv = lerCsv(arquivo);
		int semestres = requisicao.quantidadeSemestres() == null ? 0 : requisicao.quantidadeSemestres();
		Fluxo fluxo = importacao.criarFluxo(curso, nome, requisicao.vigenciaInicio(),
				requisicao.creditosOptativosExigidos(), StatusFluxo.RASCUNHO, csv, semestres);
		return detalhe(fluxo.getId());
	}

	/** Lê o CSV e devolve a pré-visualização, sem gravar nada. */
	@Transactional(readOnly = true)
	public PreviaImportacao validarCsv(Long cursoId, MultipartFile arquivo, UsuarioAutenticado usuario) {
		cursoGerido(cursoId, usuario);
		return previa(lerCsv(arquivo));
	}

	static PreviaImportacao previa(LeitorCsvFluxo.Resultado csv) {
		int comErro = linhasDistintas(csv.erros());
		int comAviso = linhasDistintas(csv.avisos());
		List<LinhaPrevia> disciplinas = csv.linhas()
			.stream()
			.map(l -> new LinhaPrevia(l.numero(), l.codigo(), l.nome(), l.semestre(), l.creditos(), l.cargaHoraria(),
					l.preRequisitos(), l.optativa()))
			.toList();
		return new PreviaImportacao(csv.totalLinhas(), Math.max(0, csv.totalLinhas() - comErro), comErro, comAviso,
				csv.valido(), disciplinas, csv.erros(), csv.avisos());
	}

	/** Linhas de disciplina com algum problema; o cabeçalho (linha 1) não conta. */
	private static int linhasDistintas(List<DetalheErro> problemas) {
		return (int) problemas.stream().map(DetalheErro::linha).filter(l -> l != null && l > 1).distinct().count();
	}

	/** CSV em UTF-8 (com ou sem BOM); outra codificação é rejeitada em vez de virar texto trocado. */
	static LeitorCsvFluxo.Resultado lerCsv(MultipartFile arquivo) {
		if (arquivo == null || arquivo.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Envie um arquivo CSV",
					List.of(DetalheErro.campo("arquivo", "Arquivo vazio")));
		}
		if (arquivo.getSize() > TAMANHO_MAXIMO_CSV) {
			throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "Arquivo maior que o limite de 5 MB");
		}
		try {
			String conteudo = StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(arquivo.getBytes()))
				.toString();
			return LeitorCsvFluxo.ler(conteudo);
		}
		catch (CharacterCodingException e) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "O arquivo precisa estar em UTF-8",
					List.of(DetalheErro.campo("arquivo", "Salve a planilha como CSV UTF-8 e envie de novo")));
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	Curso cursoGerido(Long cursoId, UsuarioAutenticado usuario) {
		Curso curso = cursoRepository.findById(cursoId)
			.orElseThrow(() -> ApiException.naoEncontrado("Curso não encontrado"));
		autorizacaoCurso.exigirGestao(curso.getId(), usuario);
		return curso;
	}

	/** O nome é único no curso (uk_fluxo_curso_nome). */
	void exigirNomeLivre(Curso curso, String nome) {
		if (fluxoRepository.findByCursoIdAndNome(curso.getId(), nome).isPresent()) {
			throw ApiException.conflito("Já existe um fluxo com esse nome neste curso",
					List.of(DetalheErro.campo("nome", "Escolha outro nome, ex.: o ano e semestre de início")));
		}
	}

	FluxoDetalhe detalhe(Long fluxoId) {
		FluxoCarregado carregado = fluxoService.carregar(fluxoId);
		return mapeador.detalhe(carregado, fluxoService.rotuloDe(carregado.fluxo()), null);
	}

	private Fluxo novoRascunho(Curso curso, String nome, NovoFluxoRequest requisicao) {
		return fluxoRepository.save(new Fluxo(curso, nome, requisicao.vigenciaInicio(), StatusFluxo.RASCUNHO,
				requisicao.creditosOptativosExigidos()));
	}

	private void criarSemestres(Fluxo fluxo, int primeiro, int ultimo, Map<Integer, String> titulos) {
		List<SemestreFluxo> semestres = new ArrayList<>();
		for (int numero = primeiro; numero <= ultimo; numero++) {
			semestres.add(new SemestreFluxo(fluxo, numero, titulos.get(numero)));
		}
		// As disciplinas referenciam (fluxo_id, semestre): os semestres precisam existir antes
		semestreRepository.saveAllAndFlush(semestres);
	}

	/**
	 * Copia semestres (com títulos), disciplinas (inclusive externas e pendentes), ordem e
	 * pré-requisitos. Equivalências e ofertas não são copiadas: pertencem ao fluxo de origem.
	 */
	private void duplicar(FluxoCarregado base, Fluxo novo, int quantidadeSemestres) {
		Map<Integer, String> titulos = new HashMap<>();
		int semestresBase = 0;
		for (SemestreFluxo s : base.semestres()) {
			titulos.put(s.getNumero(), s.getTitulo());
			semestresBase = Math.max(semestresBase, s.getNumero());
		}
		criarSemestres(novo, 1, Math.max(semestresBase, quantidadeSemestres), titulos);

		Map<Long, Disciplina> copiaDe = new HashMap<>();
		for (Disciplina d : base.disciplinas()) {
			Disciplina copia = new Disciplina(novo, d.getCodigo(), d.getNome(), d.getCreditos(), d.getCargaHoraria(),
					d.getTipo(), d.getSemestre(), d.getOrdem(), d.isPendente());
			copiaDe.put(d.getId(), disciplinaRepository.save(copia));
		}
		for (Disciplina d : base.disciplinas()) {
			Disciplina copia = copiaDe.get(d.getId());
			for (Disciplina requisito : d.getPreRequisitos()) {
				copia.getPreRequisitos().add(copiaDe.get(requisito.getId()));
			}
		}
		disciplinaRepository.saveAllAndFlush(copiaDe.values());
	}
}
