# La Coca • Portal e administração

## Operação

O projeto mantém o frontend React/Vite e o backend Java 21, Spring Boot 4.1.1, Spring MVC, JPA e PostgreSQL. Foi usada a atualização de correção 4.1.1 porque os módulos de segurança e e-mail estavam disponíveis localmente nessa versão. O Maven já inclui frontend/dist no JAR. As novas consultas e transações de acesso usam JdbcTemplate no mesmo banco e sob o mesmo gerenciador de transações do Spring.

1. Faça backup do PostgreSQL e do diretório de fotos antes de implantar. Configure as variáveis no ambiente do processo. O arquivo .env do Compose não é carregado automaticamente pela JVM.
2. No diretório frontend, execute `npm ci` e `npm run build`. Na raiz execute `.\mvnw.cmd package` com JDK 21 e banco de teste. Os testes de contexto iniciam Hibernate. Use ambiente separado e sem variáveis de administrador para a compilação.
3. Para rodar o JAR, execute `java -jar target/lacoquinha-0.0.1-SNAPSHOT.jar` na raiz do projeto, com as variáveis do ambiente de destino. Ajuste APP_ORIGIN para a origem pública exata, sem barra final. O servidor usa 8080 por padrão.
4. Para desenvolvimento com Vite, deixe VITE_API_URL vazio, use SERVER_PORT=8081 no Spring e rode `npm run dev` em frontend. Acesse http://localhost:5173. A autenticação usa a mesma origem via proxy. Em produção use HTTPS e a mesma origem para o frontend e a API.

### Configuração

| Variável | Uso |
| --- | --- |
| DB_PASSWORD | Senha do PostgreSQL. Os padrões locais são localhost:5432/la_coca e usuário postgres. |
| SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME | Alternativas para a conexão. Use um banco exclusivo nos testes. |
| APP_ORIGIN | Origem absoluta dos links de convite e recuperação. Padrão http://localhost:5173. |
| COOKIE_SECURE | true em HTTPS. O padrão false permite desenvolvimento local. |
| INVITE_HOURS | Duração em horas. Padrão 48. |
| SPRING_MAIL_HOST, SPRING_MAIL_PORT | Servidor SMTP com STARTTLS, normalmente porta 587. |
| SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD | Usuário e segredo SMTP. |
| MAIL_FROM | Endereço de envio autorizado pelo provedor. |

### Execução local com o frontend empacotado

Com Node 22.9+ e JAVA_HOME apontando ao JDK 21, execute `node iniciar-local.cjs` na raiz após o build do frontend e o empacotamento Maven. O script usa o JAR com perfil local, lê o .env local e usa DB_PASSWORD ou POSTGRES_PASSWORD do Compose. Serve tudo em http://localhost:5173 sem precisar iniciar o Vite em paralelo. O arquivo application-local.properties na raiz é ignorado pelo Git. Use server.address=127.0.0.1, spring.datasource.url=jdbc:postgresql://127.0.0.1:5433/la_coca, APP_ORIGIN=http://localhost:5173, ADMIN_EMAIL e app.google-required=true. Essa opção reserva o acesso administrativo ao Google mesmo antes da configuração do cliente e impede o uso de senha local. Insira GOOGLE_CLIENT_ID e GOOGLE_CLIENT_SECRET no ambiente privado ou no arquivo local e reinicie. Mantenha application-local.properties fora de src/main/resources e fora do JAR.

### Administrador com login Google

1. Em [Google Auth Platform](https://console.cloud.google.com/auth/clients), configure a tela de consentimento e crie um cliente OAuth do tipo Aplicativo da Web. Se estiver em teste, inclua o administrador entre os usuários de teste.
2. Para Vite local, cadastre exatamente `http://localhost:5173/login/oauth2/code/google` nos URIs de redirecionamento autorizados. Para o JAR local na porta padrão, use `http://localhost:8080/login/oauth2/code/google`. Em produção use a origem HTTPS do site seguida de `/login/oauth2/code/google`. Mantenha o mesmo domínio e porta desde a entrada até o retorno. Não misture localhost e 127.0.0.1.
3. Configure no processo Java GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET e APP_ORIGIN (a origem correspondente, sem caminho). Não exponha o segredo em VITE_*, no Git ou no chat. Reinicie o backend. Se ainda não existir ADMIN, defina ADMIN_EMAIL com o Gmail ou Google Workspace autorizado somente na primeira inicialização. Nesse modo não é preciso fornecer ADMIN_PASSWORD. O inicializador usa uma senha aleatória inacessível. Se já existir administrador, o e-mail precisa coincidir com o cadastro.
4. Abra APP_ORIGIN/admin ou escolha Entrar com Google no login. O Spring conduz o fluxo OpenID Connect com o Google. Após validar o token, o sistema exige e-mail verificado de Gmail ou Workspace e conta ADMIN ativa. O primeiro acesso vincula o identificador estável do Google à conta existente. A migration incremental V3__google.sql adiciona google_sub único. O callback descarta os tokens e cria a sessão local. Não há promoção de USER. Consulte [OpenID Connect do Google](https://developers.google.com/identity/openid-connect/openid-connect).
5. Com a integração ativa, senha local e recuperação local ficam reservadas aos participantes. Uma conta administrativa já vinculada continua bloqueada para senha mesmo se as variáveis Google forem removidas. Restaure a configuração para voltar a entrar. Sem ambas as variáveis a integração não é ativada. A autenticação de administrador ainda sem vínculo segue o modo local abaixo.

**Primeiro administrador sem Google.** Apenas na primeira inicialização do servidor de destino, injete ADMIN_EMAIL e ADMIN_PASSWORD pelo gerenciador de segredos ou ambiente privado do processo. Use senha exclusiva de alta entropia com pelo menos 12 caracteres. Não grave a senha no repositório, em argumentos de linha de comando ou no histórico do terminal. Inicie uma instância, valide o login e remova as duas variáveis antes de reiniciar. O inicializador não substitui credenciais e não cria outro administrador quando já existe um. Conflito com e-mail em uso impede a criação. Não há cadastro público de ADMIN.

### Painel e portal no mesmo navegador

O painel usa /admin/session e /admin/logout com o cookie LACOCA_ADMIN. O portal usa /users/session e /users/logout com LACOCA_USER. Cada área possui um repositório Spring Session em memória e proteção CSRF independente. Os endpoints de negócio continuam restritos pelo perfil no backend. Login, convite e retorno OAuth usam a sessão temporária do servlet. A entrada bem-sucedida substitui somente a sessão do perfil retornado pelo banco. Uma aba já autenticada do outro perfil continua funcionando. Sair em uma área não encerra a outra.

A raiz abre o único ambiente conectado. Se os dois estiverem conectados, a tela de entrada oferece os dois atalhos. Para testar, mantenha /admin em uma aba e abra o convite em outra. Se já aceitou o convite, use o login Google normal com a conta do participante. Duas pessoas que compartilham fisicamente o computador devem usar perfis de navegador diferentes ou encerrar a sessão administrativa antes de entregar o computador, pois o navegador pode abrir qualquer uma das sessões ativas. Reiniciar o servidor encerra ambas.

### Banco e regras

O script V1 existente continua em uso. Após o Hibernate preparar as tabelas existentes, o inicializador executa V2__acesso.sql, idempotente. Ele cria conta e convite com UUIDs, chaves estrangeiras para pessoas_model, administrador emissor, restrições de unicidade e índice de convite aberto. A pessoa pode existir sem conta. O vínculo USER é único. O ADMIN não precisa de pessoa. O perfil depende do servidor. O estado de convite decorre dos horários de criação, expiração, cancelamento e uso. A exclusão de uma pessoa sem conta também exclui seus convites. Uma conta vinculada impede exclusão da pessoa por chave estrangeira. Para reverter a aplicação, mantenha as tabelas adicionais e o backup. Uma reversão para código anterior exige bloquear acesso público, pois a versão anterior não autentica. Não há remoção automática de contas ou tabelas.

Cada consulta do portal parte de conta.pessoa e participante_model. O servidor verifica a participação específica antes de carregar o cronograma e verifica a relação entre participantes antes de entregar fotos. Ciclos antigos continuam disponíveis enquanto o vínculo existir. O painel anterior permite adicionar e reordenar participantes. Nenhuma operação nova apaga vínculos históricos. Após atualizar a página, mudanças de participação, status e cadastro são consultadas novamente.

A confirmação usa agendamento_model.confirmado_em em UTC com precisão de microssegundos. O portal mostra o instante em America/Cuiaba. O histórico usa os mesmos agendamentos PAGAMENTO com status PAGO do painel. Sem instante registrado, mostra indisponível, ordena esses registros por último e usa a data prevista no filtro. Não existe campo separado de pagamento efetivo. O seletor global filtra o ciclo. A página também filtra pessoa e período. A progressão segue a contagem do dashboard original, inclusive o tratamento existente dos adiamentos.

### Fluxos e segurança

- Em Pessoas, abra Gerenciar acesso, informe o e-mail Google autorizado, escolha **Gerar convite** e depois **Copiar link**. Compartilhe manualmente com a pessoa. Nenhum convite é enviado pelo servidor. Um novo link substitui o anterior e o original não pode ser recuperado após sair da página.
- Com Google configurado, o participante abre o link e escolhe **Entrar com Google**. O servidor guarda na sessão apenas o hash do convite associado ao state do fluxo OAuth. Após validar o ID token, exige o e-mail autorizado confirmado de Gmail ou Workspace. A criação da conta USER vinculada e o consumo do convite ocorrem em uma única instrução SQL, sem senha, código de e-mail ou SMTP. A entrada posterior pelo Google exige vínculo ativo e o mesmo identificador. Contas locais anteriores mantêm o acesso por senha. Sem cliente Google configurado, o fluxo anterior de confirmação de endereço com código e senha permanece disponível.
- Tokens aleatórios de 256 bits, hashes SHA-256 dos tokens e códigos, senhas com PBKDF2 do Spring Security e sal individual. Recuperação com link único por 30 minutos. Sem SMTP configurado a API informa a indisponibilidade. A recuperação usa tarefa em memória para evitar que a duração do SMTP revele uma conta. Falhas de envio de recuperação geram aviso no servidor e invalidam o token. Não há fila durável.
- Sessões HTTP no servidor, rotação no login, cookie HttpOnly e SameSite=Lax, CSRF padrão do Spring Security, CSP, política de referência no-referrer e renderização escapada no React. A sessão normal expira após 30 minutos de inatividade. Lembrar de mim mantém o cookie por sete dias. Reiniciar o servidor encerra sessões em memória. Desativar uma conta ou trocar a senha invalida sessões pela versão da conta.
- Limites por IP e operação em janelas de dez minutos, compartilhados apenas dentro da instância. Em produção configure IP real somente em proxy confiável e proteção adicional na borda. Não registre corpos, cookies ou caminhos completos de /convite e /redefinir-senha em proxies, monitoramento ou analytics. Não habilite depuração de SMTP ou de parâmetros SQL.
- Para destinatários externos, publique o portal com HTTPS e configure APP_ORIGIN com uma origem acessível aos participantes. Cadastre também a URL de retorno correspondente no Google. Um link de localhost não funciona no celular do participante. Se o cliente OAuth estiver em teste, inclua os participantes autorizados entre os usuários de teste no Google Cloud.

## Rotas

| Ambiente | Caminhos |
| --- | --- |
| Entrada | /, /login, /convite/{token}, /recuperar-senha, /redefinir-senha/{token} |
| Administração | /admin, /admin/pessoas, /admin/ciclos, /admin/agendamentos (dashboard), /admin/calendario, /admin/historico |
| Participante | /users, /users/calendario, /users/historico, /users/ciclos, /users/perfil |
| API de autenticação | GET /auth/session e POST em /auth/convite/google, /auth/login, /auth/logout, /auth/convite, /auth/codigo, /auth/aceitar, /auth/recuperar, /auth/redefinir |
| API administrativa | /pessoas, /ciclos, /agendamentos existentes, GET /acessos e POST /acessos/{pessoa}/convite, /cancelar ou /ativo?ativo=true ou false sob o mesmo prefixo |
| API do participante | GET /portal, /portal/ciclos/{id}, /portal/foto/{id} e POST /portal/senha |

O gerenciamento de agendamentos continua integrado ao dashboard, aos ciclos e ao calendário, sem página administrativa duplicada.

## Arquivos e referências

Novos arquivos de frontend em frontend/src incluem Entrada.jsx, Acesso.jsx, Portal.jsx, portal.css e assets/la-coca.png. Foram modificados frontend/index.html, frontend/.env.example, frontend/vite.config.js, src/main.jsx, src/App.jsx e src/services/api.js dentro do frontend. O aplicativo compartilha Avatar, Estado, Icon, Modal, Calendario, formatação de datas e indicadores. O histórico administrativo original permanece disponível. Os formulários compartilham os campos de senha.

No pacote com.lacoca.lacoquinha foram criados Controller/Acesso.java, Controller/Paginas.java e Controller/Portal.java. Foram alterados Config/WebConfig.java, DTO/ResponseDTO/AgendamentoResponseDTO.java, Exception/GlobalExceptionHandler.java, Service/AgendamentoService.java e Repository/ParticipanteRepository.java. Também foram alterados pom.xml e src/main/resources/application.properties. Novos arquivos de banco, teste e documentação incluem src/main/resources/db/migration/V2__acesso.sql, src/test/java/com/lacoca/lacoquinha/PortalTests.java e PORTAL.md.

Os HTMLs la_coca_login.html e la_coca_vis_o_do_usu_rio.html contêm o mesmo PNG de 1376 × 768, extraído sem conversão. SHA-256 f42f682c5dcbe0e9ad49ba46b5636822b4f7f772a3d808326522c1e383fd1fd1. O painel foi comparado à captura screenshot-2026-12-14-090604.png. As fotos usam o serviço de uploads existente ou iniciais. Red Hat Display, Commissioner e Material Symbols dependem do Google Fonts.

**Foto de fundo pendente.** A URL original abaixo redirecionou para a autenticação do Google. Não foi incluída foto substituta. Coloque somente a imagem original em frontend/src/assets/login.jpg, login.jpeg, login.png ou login.webp e refaça o build. O componente compartilhado já aplica cobertura centralizada e camada escura de 35%.

https://lh3.googleusercontent.com/aida/ALJJyrAsnpWE6kDE_dncUEkPipvTOZjlKrMBBeZ32zqgs52fGvVJdI2trZs0dlRqJRqDbdwI7k0RAJIzOeWqHiLRpsH0EbQoNZzFKCB-qNX6FjrjlVUc4ol_uS8MkCMhcfDd_bAAK-c3gV7NMF2zRsgGHDdeV0RThxgtX1PBaEotJH4BiZCqDOf9uSAfHe2yUIoa7qtGYLYFXuBMQCdss9tQylqZogvPDPrZtwcZiRV-J9wSbj0

## Validação

Com banco PostgreSQL local descartável chamado lacoca_test, defina PORTAL_TEST_DATABASE e SPRING_DATASOURCE_URL para a URL JDBC no formato jdbc:postgresql://127.0.0.1:PORTA/lacoca_test. Configure DB_PASSWORD, faça o build do frontend e execute `.\mvnw.cmd test`. O teste de integração só é habilitado para esse padrão de URL e cria registros de teste. Nunca aponte para a base de uso real. O remetente de teste captura mensagens apenas em memória.

### Resultados desta implementação

- Build Vite aprovado. Maven executou LacoquinhaApplicationTests e PortalTests com zero erros, falhas ou testes ignorados no PostgreSQL 18 temporário. Na etapa de testes a base de trabalho ficou isolada. Na configuração local posterior, a aplicação aplicou V2 e V3 no banco do Compose e cadastrou o primeiro administrador com acesso reservado ao Google.
- O teste de integração HTTP cobriu login dos dois perfis, credenciais inválidas, CSRF, logout, autorização, cancelamento, expiração, substituição, aceitação concorrente, rejeição de reuso, tentativa de alterar o perfil, unicidade do vínculo, ciclos permitidos e proibidos, inclusão em outro ciclo, pagamentos de pessoa sem conta, geração de agenda, confirmação, histórico administrativo, adiamento, desativação, reativação, recuperação, uso único do link e alteração de senha.
- Na primeira execução, omitir o campo lembrar causava erro de leitura do JSON. Foi adotado um valor opcional. O teste da confirmação também detectou diferença de precisão entre Instant e PostgreSQL, corrigida no momento de gravar.
- Brave headless em larguras de 360, 768, 800 e 1366 px. As verificações incluíram login e redirecionamento, painel e Pessoas, recuperação e convite inválido, portal, troca de ciclo, calendário com histórico, histórico dedicado, perfil e ciclos. Nenhum transbordamento horizontal da página ou elemento img quebrado nas amostras. A fotografia ausente é um fundo CSS e permanece pendente. O calendário móvel passou a usar símbolos e o menu móvel passou a usar um seletor. A última mudança de resolução da rota administrativa de agendamentos passou no build e não teve nova captura de navegador.
- Não foram testados envio SMTP real, implantação com HTTPS e proxy, fotos reais dos participantes, todas as ações antigas da interface ou comparação visual pixel a pixel. Os testes não equivalem a uma auditoria de segurança.
