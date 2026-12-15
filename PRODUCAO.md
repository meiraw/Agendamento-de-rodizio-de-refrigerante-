# Operação em produção — La Coca

Este documento prepara a operação sem definir um domínio ou provedor. Preencha os valores demonstrativos de `.env.example` no gerenciador de segredos da hospedagem; não copie credenciais reais para o repositório.

## Credenciais e Google OAuth

As credenciais OAuth são lidas do ambiente (`GOOGLE_CLIENT_ID` e `GOOGLE_CLIENT_SECRET`). `application-local.properties` é configuração local ignorada pelo Git; as entradas locais do cliente OAuth foram removidas. O novo segredo deve vir do Google Cloud.

Para desenvolvimento, o inicializador local carrega o `.env` privado da raiz. Depois de rotacionar a credencial, adicione nela as duas variáveis Google (sem prefixo `VITE_`) e reinicie. Não cole o novo segredo em `application-local.properties`, no código ou neste documento. O `.env.example` contém somente marcadores.

Como o segredo já foi compartilhado anteriormente, considere-o comprometido. No Google Cloud Console, abra o cliente OAuth Web existente, crie/rotacione o segredo, atualize `GOOGLE_CLIENT_SECRET` na hospedagem e reinicie uma instância. Valide o login administrativo. Depois revogue o segredo anterior. O identificador de cliente permanece no backend e não deve ser incluído em `VITE_*`.

Cadastre no cliente OAuth o URI de redirecionamento exato:

```text
${APP_ORIGIN}/login/oauth2/code/google
```

Substitua a expressão pela origem HTTPS definitiva, sem barra final. A aplicação valida que `APP_ORIGIN` seja HTTPS, público e somente uma origem. Não foi escolhido um domínio neste projeto.

## Variáveis de ambiente

O perfil `prod` exige configuração explícita. `SPRING_PROFILES_ACTIVE=prod` deve ser definido pelo serviço de execução. Valores em `.env.example` são marcadores e não são credenciais utilizáveis.

| Variável | Uso |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | Use `prod` na hospedagem. |
| `SPRING_DATASOURCE_URL` | JDBC URL do PostgreSQL de produção. |
| `SPRING_DATASOURCE_USERNAME` / `DB_PASSWORD` | Conta de banco de privilégio mínimo e segredo. |
| `APP_ORIGIN` | Origem HTTPS pública; base dos links de convite e recuperação. |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | Cliente OAuth Web configurado no Google Cloud. |
| `ADMIN_EMAIL` | E-mail autorizado do administrador inicial; necessário somente se a conta ainda não existir. |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | SMTP autenticado com STARTTLS. Necessário para habilitar recuperação de senha em produção. |
| `MAIL_FROM` | Remetente autorizado pelo serviço SMTP. |
| `FOTOS_DIR` | Diretório persistente para fotos. Deve ser montado pela hospedagem. |
| `DB_MIGRATE_ON_START` | Em produção deve permanecer `false`; migrations são executadas separadamente. |

O processo deve escutar em rede privada atrás do proxy. `server.forward-headers-strategy=framework` só é seguro quando o proxy confiável remove cabeçalhos encaminhados enviados pelo cliente e define seus próprios. O proxy/plataforma deve redirecionar HTTP para HTTPS. A aplicação não habilita acesso HTTP público.

## Banco, migrations e recuperação

O perfil de produção define `ddl-auto=validate` e desativa SQL init e migrations automáticas. Antes do primeiro start e de cada atualização:

1. Coloque a aplicação em manutenção ou interrompa gravações.
2. Gere um backup PostgreSQL em formato custom com `pg_dump`, usando os parâmetros do provedor. O cliente solicita a senha interativamente se ela não vier do gerenciador de segredos; não a coloque na linha de comando.

```powershell
$backupDir = 'D:\BACKUPS_RESTRITOS_FORA_DO_REPOSITORIO'
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
pg_dump --host $env:PGHOST --port $env:PGPORT --username $env:PGUSER `
  --format=custom --file (Join-Path $backupDir 'la-coca.dump') --dbname $env:PGDATABASE
pg_restore --list (Join-Path $backupDir 'la-coca.dump')
Get-FileHash (Join-Path $backupDir 'la-coca.dump') -Algorithm SHA256
```

3. Armazene o dump e seu checksum fora do servidor da aplicação, com acesso restrito.
4. Teste a restauração em um banco isolado e descartável, nunca sobre a base principal. Crie um banco vazio dedicado ao teste e restaure sem opção de limpeza:

```powershell
createdb --host $env:PGHOST --port $env:PGPORT --username $env:PGUSER lacoca_restore_test
pg_restore --host $env:PGHOST --port $env:PGPORT --username $env:PGUSER `
  --exit-on-error --no-owner --dbname lacoca_restore_test (Join-Path $backupDir 'la-coca.dump')
```

Use um nome exclusivo e confirme que `lacoca_restore_test` é descartável e isolado antes de executar esses comandos. Compare contagens de pessoas, ciclos, participantes e agendamentos com a origem conhecida. Execute `db/migrate-production.sql` nessa cópia restaurada para ensaiar a atualização. Não aponte o teste à base principal.
5. Execute `psql` sobre `db/migrate-production.sql` somente na janela aprovada, com `ON_ERROR_STOP`. O script usa transação PostgreSQL, advisory lock transacional e scripts idempotentes V1–V3; falhas abortam a transação. Ele registra as versões aplicadas em `la_coca_schema_version`. A aplicação verifica esse registro e recusa inicialização com esquema incompleto.

```powershell
psql --host $env:PGHOST --port $env:PGPORT --username $env:PGUSER `
  --dbname $env:PGDATABASE --set ON_ERROR_STOP=1 --file .\db\migrate-production.sql
```

O cliente pedirá autenticação se ela não estiver fornecida pelo mecanismo privado do ambiente.
6. Inicie o JAR com `SPRING_PROFILES_ACTIVE=prod`, confira a validação do Hibernate e teste autenticação e leitura dos dados.
7. Em caso de falha, mantenha o site em manutenção. Restaure o backup apenas para uma base isolada durante o ensaio. Restaurar a base principal é operação de alto risco e sobrescreve alterações posteriores ao backup; requer decisão operacional do responsável.

Não execute os scripts diretamente contra a base de produção sem backup validado e janela de manutenção. Para futuras mudanças, crie uma migration incremental, inclua sua execução e registro no script transacional e teste em cópia restaurada. Não altere nem remova os registros históricos.

## Sessões e escala

As sessões ADMIN e USER usam repositórios em memória separados e cookies separados (`LACOCA_ADMIN` e `LACOCA_USER`), HttpOnly, SameSite Lax e expiração de inatividade. O perfil `prod` marca os cookies como Secure. Para o porte atual, a implantação recomendada é **uma instância da aplicação**. Reinício ou deploy encerra todas as sessões; durante OAuth, o fluxo também deve voltar à mesma instância. Essa política exige novo login após manutenção.

Não execute réplicas horizontais com a implementação atual. Se a hospedagem exigir mais de uma instância ou continuidade de sessão durante reinícios, implemente e teste antes um repositório compartilhado de sessões (JDBC ou Redis), incluindo as duas áreas e o estado temporário OAuth. Não habilite escalabilidade automática enquanto isso não estiver pronto.

## Fotografias e recursos estáticos

As fotografias de participantes são arquivos locais associados pelo nome armazenado na pessoa. Configure `FOTOS_DIR` para volume persistente, com permissões de leitura/escrita restritas à aplicação. A perda do volume torna as fotos indisponíveis mesmo que os registros do banco permaneçam. O logotipo, a imagem de fundo do login e os demais recursos estáticos são empacotados no frontend/JAR e não dependem desse volume.

Inclua o diretório de fotos em backup consistente com a base. Para backup, arquive os arquivos e guarde checksums. Exemplo PowerShell, substituindo o caminho pela pasta persistente configurada:

```powershell
$fotoDir = 'CAMINHO_DA_PASTA_PERSISTENTE'
$backupDir = 'D:\BACKUPS_RESTRITOS_FORA_DO_REPOSITORIO'
tar -czf (Join-Path $backupDir 'fotos-pessoas.tar.gz') -C $fotoDir .
Get-FileHash (Join-Path $backupDir 'fotos-pessoas.tar.gz') -Algorithm SHA256
```

Para recuperação, extraia em um diretório persistente isolado, confira checksum e nomes e só então configure `FOTOS_DIR`. Não extraia por cima da pasta ativa nem use diretório temporário de container.

O upload agora valida assinatura JPEG/PNG/WEBP, tipo declarado quando reconhecido, limite de 5 MB e dimensões para JPEG/PNG. WEBP é conferido pela assinatura do contêiner, sem decodificação porque o JDK não inclui leitor WEBP padrão. Após a implantação, faça teste controlado com formatos válidos e arquivo adulterado.

## SMTP e recuperação de senha

Em produção, o perfil exige SMTP e remetente. Sem essas variáveis a aplicação não inicia; assim, a tela de recuperação não fica publicada prometendo um serviço inoperante. O envio real ainda depende de credenciais e teste no provedor. Links são montados a partir de `APP_ORIGIN`; o token existente é aleatório, armazenado como hash, expira em 30 minutos e é invalidado após uso. Não registre URL completa de redefinição em proxy, logs, analytics ou monitoramento.

## Checklist de release

- Segredo OAuth rotacionado, callback HTTPS exato e login ADMIN testado.
- Domínio definido; `APP_ORIGIN` não contém localhost nem caminho.
- Certificado HTTPS ativo, redirecionamento HTTP→HTTPS no proxy e cookies Secure.
- Uma instância somente, até sessões compartilhadas serem implementadas.
- Backup do banco e fotos validado por restauração isolada.
- Script de migration executado uma única vez com lock e versão registrada.
- SMTP testado de ponta a ponta; recuperação recebida, expirada e reutilização recusada.
- Volume de fotos persistente e acessível após reinicialização.
- Build e testes backend executados em ambiente isolado antes de liberar tráfego.
