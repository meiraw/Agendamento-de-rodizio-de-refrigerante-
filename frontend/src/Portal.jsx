import {useEffect,useState} from 'react';
import {Avatar,Calendario,Estado,Icon,indicadores,dataPt} from './App';
import {Senhas} from './Entrada';
import {request,post,logout} from './services/api';
import logo from './assets/la-coca.png';

const pages = {'':'Visão geral',calendario:'Calendário',historico:'Histórico de pagamentos',ciclos:'Meus ciclos',perfil:'Minha conta'};
const page = location.pathname.split('/')[2] || '';
const zone = {timeZone:'America/Cuiaba'};
const day = date => new Date(date).toLocaleDateString('sv-SE',zone);

export default function Portal({account}) {
  const [profile,setProfile] = useState();
  const [data,setData] = useState();
  const [id,select] = useState('');
  const [error,fail] = useState('');
  const key = 'ciclo-'+account.pessoa;
  function choose(value) {
    sessionStorage.setItem(key,value);
    select(value);
  }
  useEffect(()=>{
    request('/portal').then(p=>{
      setProfile(p);
      const today=day(Date.now());
      select((p.ciclos.find(c=>c.id===sessionStorage.getItem(key)) ||
        p.ciclos.find(c=>c.ativo && c.dataInicio<=today && c.dataFim>=today) ||
        p.ciclos.find(c=>c.ativo) || p.ciclos[0])?.id || '');
    }).catch(e=>fail(e.message));
  },[]);
  useEffect(()=>{
    if (!id) return;
    const controller = new AbortController();
    fail('');
    request('/portal/ciclos/'+id,{signal:controller.signal}).then(result=>{
      if (!controller.signal.aborted) setData({...result,id});
    }).catch(e=>{if(!controller.signal.aborted) fail(e.message)});
    return ()=>controller.abort();
  },[id]);
  const ciclo=profile?.ciclos.find(c=>c.id===id);
  return <div className="portal">
    <div className="top"><div>
      <div className="brand"><img src={logo} alt="La Coca"/>Portal do Participante</div>
      <nav>{Object.entries(pages).map(([path,title])=><a key={path} aria-current={page===path?'page':undefined} href={path?'/users/'+path:'/users'}>{title}</a>)}
        <button onClick={logout}>Sair</button></nav>
      <div className="mobile-menu"><select aria-label="Navegação" value={page} onChange={e=>location.assign('/users'+(e.target.value?'/'+e.target.value:''))}>
        {Object.entries(pages).map(([path,title])=><option key={path} value={path}>{title}</option>)}
      </select><button onClick={logout}>Sair</button></div>
    </div></div>
    <main>
      <div className="portal-title"><div>
        <h1>{page?pages[page]:'Visão do Ciclo'}</h1>
        {!page && <p>Acompanhe o ciclo atual, o responsável da semana e os próximos pagamentos agendados.</p>}
      </div>
      {profile?.ciclos.length>1 && page!=='perfil' && <label>Ciclo<select value={id} onChange={e=>choose(e.target.value)}>
        {profile.ciclos.map(c=><option key={c.id} value={c.id}>{c.nome}</option>)}</select></label>}
      </div>
      {error && <p role="alert">{error}</p>}
      {profile && page==='perfil' && <Profile {...profile} account={account}/>}
      {profile && !ciclo && <p>Não existem ciclos disponíveis para sua conta.</p>}
      {profile && ['perfil','ciclos'].includes(page) && <article className="box"><h2>Meus ciclos</h2>
        {profile.ciclos.map(c=><a className="entry" key={c.id} href="/users" onClick={()=>choose(c.id)}>
          <strong>{c.nome}</strong> {dataPt(c.dataInicio)} – {dataPt(c.dataFim)} • {c.ativo?'Ativo':'Inativo'}</a>)}</article>}
      {ciclo && data?.id===id && <section className="flow" key={id}>
        {!page && <Overview ciclo={ciclo} {...data}/>}
        {page==='ciclos' && <article className="box"><h2>Participantes de {ciclo.nome}</h2>
          {data.pessoas.map(p=><div className="entry" key={p.id}><Avatar pessoa={p} pequeno/>{p.nome} ({p.apelido})</div>)}</article>}
        {page==='calendario' && <article className="box"><small className="mobile-menu">C • Cota　$ • Pagamento. Toque no dia para ver os detalhes.</small><Calendario leitura ciclo={ciclo} {...data}/></article>}
        {['historico','calendario'].includes(page) && <History ciclo={ciclo} {...data}/>}
      </section>}
    </main>
  </div>;
}

function Profile({pessoa,account}) {
  const [msg,set] = useState('');
  async function change(e) {
    e.preventDefault();
    const {senha,confirmacao,atual}=Object.fromEntries(new FormData(e.currentTarget));
    if(senha!==confirmacao) return set('As senhas não coincidem.');
    try { await post('/portal/senha',{senha,atual}); location.replace('/login'); }
    catch(e) { set(e.message); }
  }
  return <article className="box">
    <div className="entry"><Avatar pessoa={pessoa}/><div><h2>{pessoa.nome} ({pessoa.apelido})</h2>{account.email}</div></div>
    {account.vinculado ? <p>Você entra com o Google. Gerencie sua senha na sua conta Google.</p> : <form onSubmit={change}>
      <label>Senha atual<input name="atual" type="password" required autoComplete="current-password"/></label>
      <Senhas/><button className="submit">Alterar senha e encerrar sessões</button>{msg}
    </form>}
  </article>;
}

function Entry({item,pessoas,children}) {
  const p=pessoas.find(p=>p.id===item.pessoaId);
  return <div className="entry">
    <Avatar pessoa={p || {nome:item.pessoaNome}} pequeno/>
    <div><strong>{item.pessoaNome} {item.pessoaApelido && '('+item.pessoaApelido+')'}</strong>
      <p>{children?'Previsto para ':''}{dataPt(item.data)}</p>{children}</div>
    <Estado status={item.status}/>
  </div>;
}

function History({ciclo,pessoas,agendamentos}) {
  const [person,set]=useState('');
  const [start,from]=useState('');
  const [end,to]=useState('');
  const records=agendamentos.filter(a=>{
    const date=a.confirmadoEm?day(a.confirmadoEm):a.data;
    return a.tipo==='PAGAMENTO' && a.status==='PAGO' && (!person || a.pessoaId===person)
      && (!start || date>=start) && (!end || date<=end);
  }).sort((a,b)=>(b.confirmadoEm||'').localeCompare(a.confirmadoEm||'') || b.data.localeCompare(a.data));
  return <article className="box">
    <h2>Histórico de pagamentos • {ciclo.nome}</h2>
    <div className="filters"><label>Participante<select value={person} onChange={e=>set(e.target.value)}>
      <option value="">Todos</option>{pessoas.map(p=><option key={p.id} value={p.id}>{p.nome} ({p.apelido})</option>)}</select></label>
      <label>De<input type="date" value={start} onChange={e=>from(e.target.value)}/></label>
      <label>Até<input type="date" value={end} onChange={e=>to(e.target.value)}/></label>
    </div>
    <p>Período da confirmação em Cuiabá. Sem confirmação registrada, o filtro usa a data prevista.</p>
    {records.map(a=><Entry key={a.id} item={a} pessoas={pessoas}>
      <p>Pagamento efetivo • Data indisponível</p>
      <p>Confirmação • {a.confirmadoEm?new Date(a.confirmadoEm).toLocaleString('pt-BR',zone):'Indisponível'}</p>
      <p>{ciclo.nome}</p>
    </Entry>)}
    {!records.length && <p>Nenhum pagamento encontrado.</p>}
  </article>;
}

function Metric({title,icon,value,detail,children}) {
  return <article className={'box kpi'+(children?' blush':'')}>
    <div>{title}<Icon nome={icon}/></div>
    {children || <div><h2>{value}</h2><p>{detail}</p></div>}
  </article>;
}

function Overview({ciclo,pessoas,agendamentos}) {
  const {proximaCota,proximoPagamento,responsavel,pagamentos,pagamentosVisiveis,resumos,pagos,percentual}=indicadores(ciclo,pessoas,agendamentos);
  const today=day(Date.now());
  const others=pagamentos.filter(a=>!pagamentosVisiveis.includes(a));
  const recent=[...others.filter(a=>a.data<today).slice(-1),...others.filter(a=>a.data>=today).slice(0,2)].slice(0,2);
  return <>
    <section className="metrics">
      <Metric title="Ciclo atual" icon="autorenew" value={ciclo.nome} detail={ciclo.ativo?<><i className="dot"/>Ativo</>:'Inativo'}/>
      <Metric title="Próxima cota" icon="receipt_long" value={dataPt(proximaCota?.data)} detail={proximaCota && 'Segunda-feira'}/>
      <Metric title="Próximo pagamento" icon="payments" value={dataPt(proximoPagamento?.data)} detail={proximoPagamento && 'Sexta-feira'}/>
      <Metric title="Responsável" icon="person">
        <div className="owner">{responsavel?<><Avatar pessoa={responsavel}/><div><h3>{responsavel.apelido}</h3><p>{responsavel.nome}</p></div></>: 'Nenhum pagamento previsto'}</div>
      </Metric>
    </section>
    <section className="summary"><article className="box">
      <div className="totals"><h2>Resumo dos agendamentos</h2><b>{pagamentos.length} pagamentos</b></div>
      <div className="counts">{resumos.map(r=><div key={r.status} className={r.status}>
        <Icon nome={r.icone}/>{r.titulo}<strong>{pagamentos.filter(a=>a.status===r.status).length}</strong>
      </div>)}</div>
      {[['Pagamentos da semana',pagamentosVisiveis],['Cronograma recente',recent]].map(([title,list])=>
        <div className="entries" key={title}><h3>{title}</h3>{list.length?list.map(a=><Entry item={a} pessoas={pessoas} key={a.id}/>):<p>Nenhum pagamento.</p>}</div>)}
    </article><article className="box">
      <h2>Progresso do ciclo</h2>
      <div className="progress"><div role="progressbar" aria-label="Progresso do ciclo" aria-valuenow={percentual}>
        <div style={{height:percentual+'%'}}/></div>
        <strong>{percentual}%</strong><p>Pagamentos concluídos</p><small>{pagos} de {pagamentos.length} concluídos</small>
      </div>
    </article></section>
  </>;
}