import {useState, useEffect} from 'react';
import Admin, {Icon} from './App';
import Portal from './Portal';
import logo from './assets/la-coca.png';
import drinkBackground from './assets/login-drink.jpeg';
import {request, post} from './services/api';

const [,page,token] = location.pathname.split('/');
const background = drinkBackground;
const area = ['admin','users'].includes(page) ? page : 'auth';
const session = request('/'+area+'/session');
const home = role => role === 'ADMIN' ? '/admin' : '/users';
const invite = page === 'convite';
const login = page === 'login';
const recover = page === 'recuperar-senha';
const reset = page === 'redefinir-senha';

export default function Entrada() {
  const [account, set] = useState(null);
  const [error, fail] = useState('');
  useEffect(()=>{
    session.then(data=>{
      if (!page && data.adminOpen !== data.userOpen) return location.replace(data.adminOpen?'/admin':'/users');
      if (!page && data.adminOpen && data.userOpen) return location.replace('/login');
      if (!invite && !reset && !recover && location.pathname.split('/')[1] !== (data.perfil ? home(data.perfil).slice(1) : 'login'))
        return location.replace(data.perfil ? home(data.perfil) : '/login');
      set(data);
    }).catch(e=>fail(e.message));
    const reload = e => { if(e.persisted) location.reload(); };
    window.addEventListener('pageshow',reload);
    return ()=>window.removeEventListener('pageshow',reload);
  },[]);
  if (!account) return <div className="central">{error || 'Carregando…'}</div>;
  if (page==='admin') return <Admin/>;
  if (page==='users') return <Portal account={account}/>;
  return <Auth accountLinks={login && (account.adminOpen || account.userOpen) && <div className="open-areas">
    {account.adminOpen && <a href="/admin">Abrir painel administrativo</a>}
    {account.userOpen && <a href="/users">Abrir portal do participante</a>}
  </div>} google={account.google} pending={account.googlePending} attempted={account.googleAttempt}/>;
}

function Password({name,title,current=false}) {
  const [visible,show] = useState(false);
  return <label>{title}<span className="password">
    <input type={visible?'text':'password'} name={name} minLength={current?1:12} maxLength={256}
      placeholder={current?'Digite sua senha':'Mínimo de 12 caracteres'} required autoComplete={current?'current-password':'new-password'}/>
    <button type="button" aria-label={visible?'Ocultar senha':'Mostrar senha'} aria-pressed={visible} onClick={()=>show(!visible)}>
      <Icon nome={visible?'visibility_off':'visibility'}/>
    </button>
  </span></label>;
}

export function Senhas() {
  return <><Password name="senha" title="Nova senha"/><Password name="confirmacao" title="Confirme a senha"/></>;
}

function GoogleIcon() {
  return <svg aria-hidden="true" width="20" height="20" viewBox="0 0 48 48">
            <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/>
            <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/>
            <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.28-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24s.92 7.54 2.56 10.78l7.97-6.19z"/>
            <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.31-8.16 2.31-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/>
          </svg>;
}

const googleErrors = {
  convite: 'Use o e-mail autorizado e abra o link do convite novamente. Se o convite expirou ou já foi utilizado, consulte o administrador.',
  conta: 'Conta Google sem acesso. No primeiro acesso de participante, abra o link do convite.',
  sessao: 'A sessão do Google expirou ou mudou. Inicie o acesso novamente nesta aba.',
  cancelado: 'O acesso pelo Google foi cancelado ou recusado.',
  cliente: 'O Google recusou as credenciais do aplicativo. Confira o ID e o segredo do cliente OAuth.',
  identidade: 'Não foi possível validar a identidade ou o e-mail confirmado pelo Google.',
  troca: 'Não foi possível concluir a troca do código com o Google. Inicie o acesso novamente.',
  provedor: 'Falha na comunicação com o Google. Tente entrar novamente.'
};

function Auth({google,pending,attempted,accountLinks}) {
  const [person,set] = useState(null);
  const reason = new URLSearchParams(location.search).get('google');
  const [msg,notify] = useState(login && reason ? (Object.hasOwn(googleErrors, reason) ? googleErrors[reason] : googleErrors.provedor) : '');
  const [busy,wait] = useState(false);
  useEffect(()=>{
    if(invite) post('/auth/convite',{token}).then(set).catch(e=>notify(e.message));
  },[]);
  async function submit(e) {
    e.preventDefault();
    const {email,senha,lembrar,confirmacao,codigo}=Object.fromEntries(new FormData(e.currentTarget));
    if(confirmacao && senha!==confirmacao) return notify('As senhas não coincidem.');
    wait(true);
    notify('');
    try {
      if(login) location.replace(home((await post('/auth/login',{email,senha,lembrar:!!lembrar})).perfil));
      else if(recover) {
        await post('/auth/recuperar',{email});
        notify('Solicitação registrada. Se a conta estiver disponível, confira seu e-mail.');
      } else {
        await post(invite?'/auth/aceitar':'/auth/redefinir',{token,senha,codigo});
        await post('/auth/logout');
        location.replace('/login');
      }
    } catch(e) { notify(e.message); }
    finally { wait(false); }
  }
  async function acceptGoogle() {
    wait(true);
    try {
      const {url} = await post('/auth/convite/google',{token});
      location.assign(url);
    } catch(e) { notify(e.message); wait(false); }
  }
  async function code() {
    wait(true);
    try { await post('/auth/codigo',{token}); notify('Confira o código no e-mail. Ele vale por 15 minutos.'); }
    catch(e) { notify(e.message); }
    finally { wait(false); }
  }
  return <div className="auth" style={background?{backgroundImage:`linear-gradient(#0f172a59,#0f172a59),url('${background}')`}:undefined}><div className="auth-wrap">
    <article>
      <div className="intro">
        <img src={logo} alt="La Coca"/>
        <h1>{login?'Entrar no Portal':invite?'Você foi convidado!':recover?'Recuperar senha':'Redefinir senha'}</h1>
        <p>{login?'Acesse sua conta para acompanhar os ciclos e pagamentos da semana.':invite?'Confirme seu e-mail para acompanhar os ciclos e pagamentos no portal.':recover?'Informe o e-mail da sua conta.':'Escolha uma nova senha para entrar no portal.'}</p>
      </div>
      {login && accountLinks}
      {login && pending && <p role="status">Acesso administrativo aguardando configuração do Google. Participantes podem entrar abaixo.</p>}
      {login && google && <>
        <a className="google-admin" href="/oauth2/authorization/google">
          <GoogleIcon/>
          Entrar com Google
        </a>
        <div className="login-divider">ou entre com sua conta</div>
      </>}
      {invite && person && google && <>
        <strong>{person.nome} ({person.apelido})</strong>
        <p>Escolha a conta Google <strong>{person.email}</strong> para aceitar o convite.</p>
        <button type="button" className="google-admin" disabled={busy} onClick={acceptGoogle}>
          <GoogleIcon/>Entrar com Google
        </button>
      </>}
      {(!invite || (person && !google)) && <form onSubmit={submit}>
        {invite && <>
          <strong>{person.nome} ({person.apelido})</strong>
          <label>E-mail autorizado<input value={person.email} readOnly/></label>
          <button type="button" onClick={code} disabled={busy}>Enviar código por e-mail</button>
          <label>Código de confirmação<input name="codigo" required autoComplete="one-time-code"/></label>
        </>}
        {(login || recover) && <label>E-mail<input type="email" required name="email" placeholder="Digite o email" autoComplete="email"/></label>}
        {login && <><Password name="senha" title="Senha" current/>
          <div className="remember"><label><input type="checkbox" name="lembrar"/>Lembrar de mim</label>
          <a href="/recuperar-senha">Esqueci minha senha</a></div></>}
        {(invite || reset) && <Senhas/>}
        <button disabled={busy} className="submit">{login?'Entrar':invite?'Aceitar convite e criar conta':recover?'Solicitar recuperação':'Redefinir senha'}</button>
      </form>}
      {login && reason === "conta" && attempted && <p>Conta confirmada pelo Google nesta tentativa <strong>{attempted}</strong></p>}
      {msg && <span role="status">{msg}</span>}
      {!login && <a href="/login">Voltar ao login</a>}
    </article>
    <p>La Coca • Portal de Ciclos e Pagamentos</p>
  </div></div>;
}
