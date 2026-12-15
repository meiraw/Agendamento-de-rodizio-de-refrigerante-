import { useCallback, useEffect, useMemo, useState } from 'react';
import { agendamentosApi, ciclosApi, fotoCompleta, pessoasApi } from './services/api';
import HistoricoPagamentos from './HistoricoPagamentos';
import logoLaCoca from './assets/la-coca.png';
import {request, logout} from './services/api';
import Acesso from './Acesso';
export {Avatar, Estado, Modal, Calendario, dataPt, Icon};

const dias = ['Dom', 'Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb'];
const meses = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const hoje = new Date().toLocaleDateString('sv-SE',{timeZone:'America/Cuiaba'});

function dataPt(data) { return data ? new Intl.DateTimeFormat('pt-BR', { dateStyle: 'medium' }).format(new Date(`${data}T12:00:00`)) : '—'; }
function iniciais(nome = '') { return nome.split(' ').filter(Boolean).slice(0, 2).map((n) => n[0]).join('').toUpperCase() || '?'; }
function Avatar({ pessoa, pequeno = false }) {
  const [falha, setFalha] = useState(null);
  const foto = fotoCompleta(pessoa?.fotoUrl);
  return foto && falha !== foto ? <img onError={()=>setFalha(foto)} className={`avatar ${pequeno ? 'pequeno' : ''}`} src={foto} alt={`Foto de ${pessoa.nome}`} /> : <span className={`avatar sem-foto ${pequeno ? 'pequeno' : ''}`}>{iniciais(pessoa?.nome || pessoa?.pessoaNome)}</span>;
}
function Estado({ status }) { return <span className={`estado ${status?.toLowerCase()}`}>{status?.toLowerCase() || 'sem status'}</span>; }
function Vazio({ children }) { return <div className="vazio">{children}</div>; }
function Erro({ children }) { return children ? <div className="erro">{children}</div> : null; }

function telaAdministrativa() {
  const pagina = location.pathname.split('/')[2];
  return ['pessoas', 'ciclos', 'calendario', 'historico'].includes(pagina) ? pagina : 'dashboard';
}

export default function App() {
  const [tela, mudar] = useState(telaAdministrativa);
  function setTela(id) {
    history.pushState({}, '', id === 'dashboard' ? '/admin' : '/admin/'+id);
    mudar(id);
  }
  useEffect(() => {
    const back = () => mudar(telaAdministrativa());
    window.addEventListener('popstate', back);
    return () => window.removeEventListener('popstate', back);
  }, []);
  const [pessoas, setPessoas] = useState([]);
  const [ciclos, setCiclos] = useState([]);
  const [cicloId, setCicloId] = useState('');
  const [agendamentos, setAgendamentos] = useState([]);
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState('');

  const carregarBase = useCallback(async () => {
    setCarregando(true); setErro('');
    try {
      const [listaPessoas, listaCiclos] = await Promise.all([pessoasApi.listar(), ciclosApi.listar()]);
      setPessoas(listaPessoas); setCiclos(listaCiclos);
      const atual = listaCiclos.find((c) => c.ativo && c.dataInicio <= hoje && c.dataFim >= hoje) || listaCiclos.find((c) => c.ativo) || listaCiclos[0];
      setCicloId((valor) => valor || atual?.id || '');
    } catch (e) { setErro(e.message); } finally { setCarregando(false); }
  }, []);
  useEffect(() => { carregarBase(); }, [carregarBase]);
  const carregarAgendamentos = useCallback(async () => {
    if (!cicloId) { setAgendamentos([]); return; }
    try { setAgendamentos(await agendamentosApi.listarPorCiclo(cicloId)); } catch (e) { setErro(e.message); }
  }, [cicloId]);
  useEffect(() => { carregarAgendamentos(); }, [carregarAgendamentos]);

  const ciclo = ciclos.find((item) => item.id === cicloId);
  const contexto = { pessoas, ciclos, ciclo, cicloId, agendamentos, setErro, recarregar: carregarBase, recarregarAgendamentos: carregarAgendamentos, selecionarCiclo: setCicloId };
  if (carregando) return <main className="central"><div className="spinner" />Carregando dados da API…</main>;
  const navegacao = [['dashboard', 'dashboard', 'Dashboard'], ['pessoas', 'group', 'Pessoas'], ['ciclos', 'refresh', 'Ciclos'], ['calendario', 'calendar_month', 'Calendário'], ['historico', 'history', 'Histórico de Pagamentos']];
  return <div className="app"><aside><div className="marca"><img className="marca-imagem" src={logoLaCoca} alt="La Coca" width="1376" height="768" /><span className="marca-subtitulo">Management Portal</span></div><button className="novo-ciclo" onClick={() => setTela('ciclos')}><Icon nome="add" />Novo ciclo</button><nav>{navegacao.map(([id, icone, texto]) => <button key={id} className={tela === id ? 'ativo' : ''} onClick={() => setTela(id)}><Icon nome={icone} />{texto}</button>)}<button onClick={logout}><Icon nome="logout" />Sair</button></nav><div className="rodape-menu"><button><Icon nome="help" />Ajuda</button></div></aside><main><header><div><p className="sobretitulo">Gestão de rodízio</p><h1>{({ dashboard: 'Dashboard', pessoas: 'Pessoas', ciclos: 'Ciclos de bebidas', calendario: 'Calendário', historico: 'Histórico de Pagamentos' })[tela]}</h1><p className="subtitulo">{({ dashboard: 'Visão do ciclo atual e dos próximos pagamentos.', pessoas: 'Gerencie as pessoas que participam do rodízio.', ciclos: 'Gerencie cronogramas e participantes.', calendario: 'Acompanhe as cotas e os pagamentos do ciclo.', historico: 'Consulte os pagamentos confirmados.' })[tela]}</p></div>{tela !== 'historico' && <CicloSelect {...contexto} />}</header><Erro>{erro}</Erro>{tela === 'dashboard' && <Dashboard key={cicloId} {...contexto} />}{tela === 'pessoas' && <Pessoas {...contexto} abrirParticipantes={() => setTela('ciclos')} />}{tela === 'ciclos' && <Ciclos key={cicloId} {...contexto} />}{tela === 'calendario' && <Calendario {...contexto} />}{tela === 'historico' && <HistoricoPagamentos ciclos={ciclos} />}</main></div>;
}

function Icon({ nome }) { return <span className="material-symbols-outlined">{nome}</span>; }

function CicloSelect({ ciclos, cicloId, selecionarCiclo }) { return <label className="seletor">Ciclo selecionado<select value={cicloId} onChange={(e) => selecionarCiclo(e.target.value)}><option value="">Nenhum ciclo</option>{ciclos.map((c) => <option key={c.id} value={c.id}>{c.nome}{c.ativo ? ' • ativo' : ''}</option>)}</select></label>; }

function Dashboard({ ciclo, pessoas, agendamentos, recarregarAgendamentos, setErro }) {
  const [filtro, setFiltro] = useState('');
  const [atualizando, setAtualizando] = useState(false);

  async function atualizarPagamento(pagamento, acao) {
    if (acao === 'adiar' && !window.confirm('Adiar este pagamento para a próxima sexta-feira e deslocar os pagamentos seguintes?')) return;
    setAtualizando(true);
    setErro('');
    try {
      await agendamentosApi[acao](pagamento.id);
      await recarregarAgendamentos();
    } catch (e) {
      setErro(e.message);
    } finally {
      setAtualizando(false);
    }
  }


  if (!ciclo) return <Vazio>Crie um ciclo para começar a acompanhar o rodízio.</Vazio>;
  const {proximaCota,proximoPagamento,responsavel,pagamentos,pagamentosVisiveis,resumos,resumoSelecionado,pagos,percentual} = indicadores(ciclo,pessoas,agendamentos,filtro);
  return <><section className="metricas"><Info titulo="Ciclo atual" valor={ciclo.nome} detalhe={ciclo.ativo ? '● Ativo' : 'Inativo'} icone="refresh" /><Info titulo="Próxima cota" valor={dataPt(proximaCota?.data)} detalhe="Segunda-feira" icone="local_drink" /><Info titulo="Próximo pagamento" valor={dataPt(proximoPagamento?.data)} detalhe="Sexta-feira" icone="payments" /><article className="card responsavel"><div className="card-cabecalho"><p>Responsável</p><Icon nome="person" /></div><div className="pessoa-responsavel">{proximoPagamento?.pessoaNome && <Avatar pessoa={responsavel || { nome: proximoPagamento.pessoaNome }} />}<div><strong>{proximoPagamento?.pessoaApelido || '—'}</strong><span>{proximoPagamento?.pessoaNome || 'Nenhum pagamento pendente'}</span></div></div></article></section><section className="dashboard-grade"><article className="painel resumo"><div className="titulo-painel"><h2>Resumo dos agendamentos</h2><span>{pagamentos.length} pagamentos</span></div>
      <div className="lista-resumo" aria-label="Filtrar pagamentos do ciclo">
        {resumos.map(({ status, titulo, icone }) => (
          <LinhaResumo key={status} status={status} titulo={titulo} icone={icone}
            quantidade={pagamentos.filter((a) => a.status === status).length}
            selecionado={filtro === status}
            selecionar={() => setFiltro(filtro === status ? '' : status)} />
        ))}
      </div>
      <section className="pagamentos-dashboard" aria-labelledby="titulo-pagamentos-dashboard" aria-busy={atualizando}>
        <h3 id="titulo-pagamentos-dashboard">{resumoSelecionado ? `Pagamentos ${resumoSelecionado.titulo.toLowerCase()} do ciclo` : 'Pagamentos da semana'}</h3>
        {pagamentosVisiveis.length === 0 ? (
          <Vazio>{filtro ? 'Nenhum pagamento com esse status neste ciclo.' : 'Nenhum pagamento agendado para esta semana.'}</Vazio>
        ) : <ul>
          {pagamentosVisiveis.map((pagamento) => (
            <li key={pagamento.id}>
              <div>
                <strong>{pagamento.pessoaNome}{pagamento.pessoaApelido && ` (${pagamento.pessoaApelido})`}</strong>
                <div className="dados-pagamento">
                  <time dateTime={pagamento.data}>{dataPt(pagamento.data)}</time>
                  <Estado status={pagamento.status} />
                </div>
              </div>
              {pagamento.status === 'PENDENTE' && <div className="botoes-pagamento">
                <button className="primario" disabled={atualizando} onClick={() => atualizarPagamento(pagamento, 'pagar')}>Marcar como pago</button>
                <button disabled={atualizando} onClick={() => atualizarPagamento(pagamento, 'adiar')}>Adiar pagamento</button>
              </div>}
            </li>
          ))}
        </ul>}
      </section></article><article className="painel progresso"><h2>Progresso do ciclo</h2><div className="copo"><div style={{ height: `${percentual}%` }} /></div><strong>{percentual}%</strong><span>Pagamentos concluídos</span></article></section></>;
}

export function indicadores(ciclo,pessoas,agendamentos,filtro) {
  const registros = agendamentos.filter((a) => a.cicloId === ciclo.id);
  const pendentes = registros.filter((a) => a.status === 'PENDENTE');
  const proximaCota = pendentes.find((a) => a.tipo === 'COTA' && a.data >= hoje);
  const proximoPagamento = pendentes.find((a) => a.tipo === 'PAGAMENTO' && a.data >= hoje);
  const responsavel = pessoas.find((pessoa) => pessoa.id === proximoPagamento?.pessoaId);
  const pagamentos = registros.filter((a) => a.tipo === 'PAGAMENTO');
  const segunda = new Date(hoje+"T12:00:00");
  segunda.setDate(segunda.getDate() - (segunda.getDay() + 6) % 7);
  const domingo = new Date(segunda);
  domingo.setDate(domingo.getDate() + 6);
  const dataLocal = new Intl.DateTimeFormat('sv-SE');
  const inicioSemana = dataLocal.format(segunda);
  const fimSemana = dataLocal.format(domingo);
  const pagamentosVisiveis = pagamentos.filter((a) => filtro
    ? a.status === filtro
    : a.data >= inicioSemana && a.data <= fimSemana);
  const resumos = [
    { status: 'PENDENTE', titulo: 'Pendentes', icone: 'schedule' },
    { status: 'PAGO', titulo: 'Pagos', icone: 'check_circle' },
    { status: 'ADIADO', titulo: 'Adiados', icone: 'event_busy' },
  ];
  const resumoSelecionado = resumos.find(({ status }) => status === filtro);
  const pagos = pagamentos.filter((a) => a.status === 'PAGO').length;
  const percentual = pagamentos.length ? Math.round((pagos / pagamentos.length) * 100) : 0;
  return {proximaCota,proximoPagamento,responsavel,pagamentos,pagamentosVisiveis,resumos,resumoSelecionado,pagos,percentual};
}

function Info({ titulo, valor, detalhe, icone }) { return <article className="card"><div className="card-cabecalho"><p>{titulo}</p>{icone && <Icon nome={icone} />}</div><strong>{valor}</strong>{detalhe && <span>{detalhe}</span>}</article>; }
function LinhaResumo({ icone, titulo, quantidade, status, selecionado, selecionar }) {
  return <button type="button" className="linha-resumo" aria-pressed={selecionado} onClick={selecionar}>
    <span className={`icone-status ${status.toLowerCase()}`} aria-hidden="true"><Icon nome={icone} /></span>
    <b>{titulo}</b>
    <strong>{quantidade}</strong>
  </button>;
}

function Pessoas({ pessoas, recarregar, setErro, abrirParticipantes }) {
  const [acessos, setAcessos] = useState([]);
  const carregar = () => request('/acessos').then(setAcessos).catch(e=>setErro(e.message));
  useEffect(()=>{carregar()},[]);
  const [edicao, setEdicao] = useState(null);
  const [salvando, setSalvando] = useState(false);
  async function remover(pessoa) { if (!confirm(`Excluir ${pessoa.nome}?`)) return; setErro(''); try { await pessoasApi.excluir(pessoa.id); await recarregar(); } catch (e) { setErro(e.message); } }
  async function salvar(evento) { evento.preventDefault(); const form = new FormData(evento.currentTarget); setSalvando(true); setErro(''); try { const dados = { nome: form.get('nome'), apelido: form.get('apelido') }; const pessoa = edicao?.id ? await pessoasApi.atualizar(edicao.id, dados) : await pessoasApi.criar(dados); const foto = form.get('foto'); if (foto?.size) await pessoasApi.enviarFoto(pessoa.id, foto); await recarregar(); setEdicao(null); } catch (e) { setErro(e.message); } finally { setSalvando(false); } }
  return <><div className="acao acao-pessoas"><button onClick={abrirParticipantes}>Gerenciar participantes</button><button className="primario" onClick={() => setEdicao({})}>+ Nova pessoa</button></div>{pessoas.length === 0 ? <Vazio>Nenhuma pessoa cadastrada.</Vazio> : <div className="grade-pessoas">{pessoas.map((pessoa) => <article className="pessoa" key={pessoa.id}><Avatar pessoa={pessoa} /><div><h3>{pessoa.nome}</h3><p>{pessoa.apelido}</p><Acesso pessoa={pessoa} acesso={acessos.find(a=>a.id===pessoa.id)} carregar={carregar}/></div><div className="acoes"><button onClick={() => setEdicao(pessoa)}>Editar</button><button className="perigo" onClick={() => remover(pessoa)}>Excluir</button></div></article>)}</div>}{edicao && <Modal titulo={edicao.id ? 'Editar pessoa' : 'Cadastrar pessoa'} fechar={() => setEdicao(null)}><form onSubmit={salvar}><Campo nome="nome" titulo="Nome" padrao={edicao.nome} minLength="5" required /><Campo nome="apelido" titulo="Apelido" padrao={edicao.apelido} minLength="4" required /><label>Foto (JPG, PNG ou WEBP; até 5 MB)<input name="foto" type="file" accept="image/jpeg,image/png,image/webp" /></label><button className="primario" disabled={salvando}>{salvando ? 'Salvando…' : 'Salvar pessoa'}</button></form></Modal>}</>;
}
function Campo({ nome, titulo, padrao, ...props }) { return <label>{titulo}<input name={nome} defaultValue={padrao || ''} {...props} /></label>; }
function Modal({ titulo, fechar, children }) { return <div className="fundo-modal" role="dialog" aria-modal="true"><section className="modal"><button className="fechar" onClick={fechar} aria-label="Fechar">×</button><h2>{titulo}</h2>{children}</section></div>; }

function Ciclos({ pessoas, ciclos, ciclo, cicloId, selecionarCiclo, recarregar, recarregarAgendamentos, setErro }) {
  const [novo, setNovo] = useState(false); const [participantes, setParticipantes] = useState([]); const [pessoaId, setPessoaId] = useState(''); const [carregandoParticipantes, setCarregandoParticipantes] = useState(false);
  const [salvandoParticipantes, setSalvandoParticipantes] = useState(false);
  const carregarParticipantes = useCallback(async () => { if (!cicloId) { setParticipantes([]); return; } setCarregandoParticipantes(true); try { setParticipantes(await ciclosApi.participantes(cicloId)); } catch (e) { setErro(e.message); } finally { setCarregandoParticipantes(false); } }, [cicloId, setErro]);
  useEffect(() => { carregarParticipantes(); }, [carregarParticipantes]);
  async function criar(evento) { evento.preventDefault(); const form = new FormData(evento.currentTarget); try { const criado = await ciclosApi.criar(Object.fromEntries(form)); await recarregar(); selecionarCiclo(criado.id); setNovo(false); } catch (e) { setErro(e.message); } }
  async function adicionar() {
    if (!pessoaId) return;
    setSalvandoParticipantes(true);
    setErro('');
    try {
      await ciclosApi.adicionarParticipante(cicloId, pessoaId);
      setPessoaId('');
      await carregarParticipantes();
    } catch (e) {
      setErro(e.message);
    } finally {
      setSalvandoParticipantes(false);
    }
  }
  async function moverParticipante(id, direcao) {
    setSalvandoParticipantes(true);
    setErro('');
    try {
      setParticipantes(await ciclosApi.moverParticipante(cicloId, id, direcao));
      await recarregarAgendamentos();
    } catch (e) {
      setErro(e.message);
    } finally {
      setSalvandoParticipantes(false);
    }
  }
  async function gerar() { if (!confirm('Gerar os agendamentos deste ciclo? Esta operação só pode ser feita uma vez.')) return; try { await agendamentosApi.gerar(cicloId); await recarregarAgendamentos(); } catch (e) { setErro(e.message); } }
  return <><div className="acao"><button className="primario" onClick={() => setNovo(true)}>+ Novo ciclo</button></div>{ciclos.length === 0 ? <Vazio>Nenhum ciclo cadastrado.</Vazio> : <div className="layout-ciclos"><section className="lista-ciclos">{ciclos.map((item) => <button className={item.id === cicloId ? 'selecionado' : ''} key={item.id} onClick={() => selecionarCiclo(item.id)}><b>{item.nome}</b><span>{item.ativo ? 'Ativo' : 'Inativo'} · começa {dataPt(item.dataInicio)}</span></button>)}</section>{ciclo && <section className="detalhe"><h2>{ciclo.nome}</h2><p>De {dataPt(ciclo.dataInicio)} a {dataPt(ciclo.dataFim)}. Primeiro pagamento: {dataPt(ciclo.primeiraSexta)}.</p><p>Primeiro responsável: <b>{ciclo.primeiroResponsavelNome} ({ciclo.primeiroResponsavelApelido})</b></p><h3>Participantes em ordem</h3>{carregandoParticipantes ? <p>Carregando…</p> : participantes.length === 0 ? <Vazio>Adicione participantes antes de gerar os agendamentos.</Vazio> : <><p className="orientacao-ordem">Ao mover um participante, o calendário atualiza os próximos pagamentos pendentes.</p>
    <ol className="lista-participantes" aria-busy={salvandoParticipantes}>
      {participantes.map((p, indice) => (
        <li key={p.id}>
          <div><b>{p.ordem}.</b> {p.pessoanome} <span>({p.pessoaapelido})</span></div>
          <div className="acoes-ordem">
            <button aria-label={`Subir ${p.pessoanome}`} disabled={salvandoParticipantes || indice === 0} onClick={() => moverParticipante(p.id, -1)}>Subir</button>
            <button aria-label={`Descer ${p.pessoanome}`} disabled={salvandoParticipantes || indice === participantes.length - 1} onClick={() => moverParticipante(p.id, 1)}>Descer</button>
          </div>
        </li>
      ))}
    </ol></>}<div className="linha"><select value={pessoaId} onChange={(e) => setPessoaId(e.target.value)}><option value="">Adicionar participante…</option>{pessoas.map((p) => <option key={p.id} value={p.id}>{p.nome} ({p.apelido})</option>)}</select><button onClick={adicionar} disabled={!pessoaId || carregandoParticipantes || salvandoParticipantes}>Adicionar</button></div><button className="primario" onClick={gerar} disabled={salvandoParticipantes}>Gerar agendamentos</button></section>}</div>}{novo && <Modal titulo="Criar ciclo" fechar={() => setNovo(false)}><form onSubmit={criar}><Campo nome="nome" titulo="Nome do ciclo" required /><Campo nome="dataInicio" titulo="Data de início" type="date" required /><Campo nome="primeiraSexta" titulo="Primeira sexta-feira" type="date" required /><label>Primeiro responsável<select name="primeiroResponsavelId" required defaultValue=""><option value="" disabled>Selecione uma pessoa</option>{pessoas.map((p) => <option key={p.id} value={p.id}>{p.nome} ({p.apelido})</option>)}</select></label><button className="primario">Criar ciclo</button></form></Modal>}</>;
}

function Calendario({ leitura=false, ciclo, agendamentos, recarregarAgendamentos, setErro }) {
  const [referencia, setReferencia] = useState(() => leitura && (hoje < ciclo.dataInicio || hoje > ciclo.dataFim) ? new Date(ciclo.dataInicio+"T12:00:00") : new Date()); const [detalhe, setDetalhe] = useState(null);
  const ano = referencia.getFullYear(), mes = referencia.getMonth(); const primeiroDia = new Date(ano, mes, 1).getDay(); const total = new Date(ano, mes + 1, 0).getDate();
  const porData = useMemo(() => agendamentos.reduce((mapa, item) => { (mapa[item.data] ||= []).push(item); return mapa; }, {}), [agendamentos]);
  async function atualizar(acao) { try { await acao(detalhe.id); await recarregarAgendamentos(); setDetalhe(null); } catch (e) { setErro(e.message); } }
  if (!ciclo) return <Vazio>Selecione ou crie um ciclo para visualizar o calendário.</Vazio>;
  const celulas = Array.from({ length: primeiroDia + total }, (_, indice) => { const dia = indice - primeiroDia + 1; if (dia < 1) return <div className="dia vazio-dia" key={`v-${indice}`} />; const data = `${ano}-${String(mes + 1).padStart(2, '0')}-${String(dia).padStart(2, '0')}`; const eventos = porData[data] || []; return <button className={`dia ${data === hoje ? 'hoje' : ''}`} key={data} aria-label={[dataPt(data), ...eventos.map(a=>[a.tipo,a.status,a.pessoaNome,a.pessoaApelido].filter(Boolean).join(" "))].join(", ")} onClick={() => eventos[0] && setDetalhe(eventos[0])}><time>{dia}</time>{eventos.map((evento) => <span className={`evento ${evento.status.toLowerCase()}`} key={evento.id} data-tipo={evento.tipo}><b>{evento.tipo}</b>{evento.pessoaNome && <small>{evento.pessoaNome}</small>}{evento.pessoaApelido && <small>{evento.pessoaApelido}</small>}</span>)}</button>; });
  return <><div className="navegacao"><button onClick={() => setReferencia(new Date(ano, mes - 1, 1))}>←</button><h2>{meses[mes]} de {ano}</h2><button onClick={() => setReferencia(new Date(ano, mes + 1, 1))}>→</button></div><div className="legenda"><Estado status="PENDENTE" /><Estado status="PAGO" /><Estado status="ADIADO" /></div><section className="calendario">{dias.map((dia) => <b className="nome-dia" key={dia}>{dia}</b>)}{celulas}</section>{detalhe && <Modal titulo={`${detalhe.tipo} · ${dataPt(detalhe.data)}`} fechar={() => setDetalhe(null)}><Estado status={detalhe.status} /><p>{detalhe.pessoaNome ? <>Responsável: <b>{detalhe.pessoaNome} ({detalhe.pessoaApelido})</b></> : 'A cota não possui responsável individual.'}</p>{!leitura && detalhe.tipo === 'PAGAMENTO' && detalhe.status === 'PENDENTE' && <div className="linha"><button className="primario" onClick={() => atualizar(agendamentosApi.pagar)}>Marcar como pago</button><button onClick={() => atualizar(agendamentosApi.adiar)}>Adiar pagamento</button></div>}</Modal>}</>;
}
