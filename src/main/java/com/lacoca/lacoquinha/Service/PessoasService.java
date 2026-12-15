package com.lacoca.lacoquinha.Service;

import com.lacoca.lacoquinha.DTO.RequestDTO.PessoasRequestDTO;
import com.lacoca.lacoquinha.Exception.ResourceNotFoundException;
import com.lacoca.lacoquinha.Model.PessoasModel;
import com.lacoca.lacoquinha.Repository.PessoasRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.io.Resource;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

@Service
public class PessoasService {

    private static final long TAMANHO_MAXIMO_FOTO = 5 * 1024 * 1024;

    private static final Map<String, String> EXTENSOES_PERMITIDAS = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp"
    );

    @Autowired
    private PessoasRepository pessoasrepository;

    @Value("${app.fotos.dir}")
    private String diretorioFotosConfigurado;

    public PessoasModel salvar ( PessoasRequestDTO dto){

        PessoasModel pessoas = new PessoasModel();
        pessoas.setNome(dto.getNome());
        pessoas.setApelido(dto.getApelido());
        return pessoasrepository.save(pessoas);
    }

    public List<PessoasModel> listarpessoas (){
        return pessoasrepository.findAll();
    }

    public PessoasModel buscarPorId (UUID id){
        return pessoasrepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("O id "+id+" não foi encontrado!"));
    }


    public PessoasModel atualizar (PessoasRequestDTO dto , UUID id ){
        PessoasModel novapessoa = buscarPorId(id);
        novapessoa.setNome(dto.getNome());
        novapessoa.setApelido(dto.getApelido());
        return pessoasrepository.save(novapessoa);
    }

    public PessoasModel salvarFoto(UUID id, MultipartFile foto) {
        PessoasModel pessoa = buscarPorId(id);
        byte[] conteudo = validarFoto(foto);
        String tipo = detectarTipo(conteudo);
        String nomeNovoArquivo = UUID.randomUUID() + EXTENSOES_PERMITIDAS.get(tipo);
        Path diretorio = obterDiretorioFotos();
        Path destino = diretorio.resolve(nomeNovoArquivo).normalize();

        if (!destino.startsWith(diretorio)) {
            throw new IllegalArgumentException("Nome de arquivo inválido.");
        }

        try {
            Files.createDirectories(diretorio);

            Files.write(destino, conteudo);
        } catch (IOException ex) {
            throw new IllegalStateException("Não foi possível salvar a foto.", ex);
        }

        String fotoAnterior = pessoa.getFotoNome();
        pessoa.setFotoNome(nomeNovoArquivo);

        PessoasModel pessoaAtualizada = pessoasrepository.save(pessoa);
        excluirArquivoSilenciosamente(fotoAnterior);

        return pessoaAtualizada;
    }

    public FotoArquivo carregarFoto(UUID id) {
        PessoasModel pessoa = buscarPorId(id);

        if (pessoa.getFotoNome() == null) {
            throw new ResourceNotFoundException("Esta pessoa não possui foto.");
        }

        Path arquivo = obterDiretorioFotos().resolve(pessoa.getFotoNome()).normalize();

        if (!arquivo.startsWith(obterDiretorioFotos())) {
            throw new ResourceNotFoundException("Foto não encontrada.");
        }

        try {
            Resource recurso = new UrlResource(arquivo.toUri());

            if (!recurso.exists() || !recurso.isReadable()) {
                throw new ResourceNotFoundException("Foto não encontrada.");
            }

            return new FotoArquivo(recurso, obterMediaType(pessoa.getFotoNome()));
        } catch (MalformedURLException ex) {
            throw new ResourceNotFoundException("Foto não encontrada.");
        }
    }


    public void deletar (UUID id){
        PessoasModel excluir = buscarPorId (id);
        pessoasrepository.delete(excluir);
    }

    private byte[] validarFoto(MultipartFile foto) {
        if (foto == null || foto.isEmpty()) {
            throw new IllegalArgumentException("Selecione uma foto.");
        }

        if (foto.getSize() > TAMANHO_MAXIMO_FOTO) {
            throw new IllegalArgumentException("A foto deve ter no máximo 5 MB.");
        }

        byte[] bytes;
        try {
            bytes = foto.getBytes();
        } catch (IOException ex) {
            throw new IllegalArgumentException("Não foi possível ler a foto.");
        }
        if (bytes.length == 0 || bytes.length > TAMANHO_MAXIMO_FOTO) {
            throw new IllegalArgumentException("A foto deve ter no máximo 5 MB.");
        }

        String tipo = detectarTipo(bytes);
        if (tipo == null) {
            throw new IllegalArgumentException("Formato inválido. Envie uma imagem JPG, PNG ou WEBP.");
        }
        String declarado = foto.getContentType();
        if (declarado != null && EXTENSOES_PERMITIDAS.containsKey(declarado.toLowerCase(Locale.ROOT))
                && !declarado.equalsIgnoreCase(tipo)) {
            throw new IllegalArgumentException("O conteúdo da foto não corresponde ao formato informado.");
        }
        if (!"image/webp".equals(tipo)) validarDimensoes(bytes);
        return bytes;
    }

    private Path obterDiretorioFotos() {
        return Paths.get(diretorioFotosConfigurado)
                .toAbsolutePath()
                .normalize();
    }

    private MediaType obterMediaType(String nomeArquivo) {
        if (nomeArquivo.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }

        if (nomeArquivo.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }

        return MediaType.IMAGE_JPEG;
    }

    private void excluirArquivoSilenciosamente(String nomeArquivo) {
        if (nomeArquivo == null) {
            return;
        }

        try {
            Files.deleteIfExists(obterDiretorioFotos().resolve(nomeArquivo).normalize());
        } catch (IOException ignored) {
        }
    }

    public record FotoArquivo(Resource arquivo, MediaType tipoConteudo) {
    }

    private String detectarTipo(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
                && (bytes[2] & 0xff) == 0xff) return "image/jpeg";
        byte[] png = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
        if (bytes.length >= png.length) {
            boolean assinatura = true;
            for (int i = 0; i < png.length; i++) assinatura &= bytes[i] == png[i];
            if (assinatura) return "image/png";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') return "image/webp";
        return null;
    }

    private void validarDimensoes(byte[] bytes) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) throw new IllegalArgumentException("Arquivo de imagem inválido.");
            var leitores = ImageIO.getImageReaders(input);
            if (!leitores.hasNext()) throw new IllegalArgumentException("Arquivo de imagem inválido.");
            ImageReader leitor = leitores.next();
            try {
                leitor.setInput(input, true, true);
                int largura = leitor.getWidth(0);
                int altura = leitor.getHeight(0);
                if (largura < 1 || altura < 1 || largura > 10000 || altura > 10000
                        || (long) largura * altura > 20_000_000L)
                    throw new IllegalArgumentException("A resolução da foto excede o limite permitido.");
            } finally {
                leitor.dispose();
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Arquivo de imagem inválido.");
        }
    }
}
