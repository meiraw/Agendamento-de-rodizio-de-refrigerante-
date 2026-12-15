import { useState } from 'react';
import { createPortal } from 'react-dom';
import { Modal } from './App';
import { post } from './services/api';

export default function Acesso({pessoa, acesso, carregar}) {
  const [open, show] = useState(false);
  const [invite, save] = useState(null);
  const [msg, message] = useState('');
  const [busy, wait] = useState(false);
  const status = acesso?.situacao;
  const active = status === 'Conta ativa';
  const pending = status === 'Convite pendente';
  const expires = invite?.expira || acesso?.expira;

  async function run(action, data) {
    wait(true);
    message('');
    try {
      const result = await post('/acessos/'+pessoa.id+'/'+action, data);
      save(result);
      await carregar();
    } catch (e) { message(e.message); }
    finally { wait(false); }
  }
  async function copy() {
    try { await navigator.clipboard.writeText(invite.link); message('Link copiado.'); }
    catch { message('Selecione o link e copie manualmente.'); }
  }
  return <>
    <small>{status}</small>
    <button className="gerir" disabled={!acesso} onClick={()=>{show(true);message('')}}>Gerenciar acesso</button>
    {open && createPortal(<Modal titulo="Gerenciar acesso" fechar={()=>show(false)}>
      <h3>{pessoa.nome} ({pessoa.apelido})</h3><p>{status}</p>
      {active || status === 'Acesso desativado' ? <>
        <p>{acesso.email}</p>
        <button disabled={busy} onClick={()=>run('ativo?ativo='+!active)}>{active?'Desativar':'Reativar'} acesso</button>
      </> : <form onSubmit={e=>{e.preventDefault();run('convite',{email:e.currentTarget.elements.email.value})}}>
        <label>E-mail da conta do participante<input name="email" type="email" readOnly={busy} required defaultValue={acesso?.email}/></label>
        {expires && <span>Expiração • {new Date(expires).toLocaleString('pt-BR')}</span>}
        {pending && invite && <>
          <label>Link para {acesso.email}<input readOnly value={invite.link} onFocus={e=>e.target.select()}/></label>
          <button type="button" onClick={copy}>Copiar link</button>
        </>}
        {pending && <><small>O link só fica disponível nesta tela até sair ou recarregar. Um novo convite invalida o anterior.</small>
          <button disabled={busy} type="button" onClick={()=>run('cancelar')}>Cancelar convite</button></>}
        {['localhost','127.0.0.1','[::1]'].includes(location.hostname) &&
          <small>Se o link começar com localhost, só abrirá neste computador. Para convidados externos, configure um endereço público.</small>}
        <button disabled={busy} type="submit" className="primario">
          {busy?'Aguarde…':expires?'Gerar novo convite':'Gerar convite'}
        </button>
      </form>}
      <p role="status">{msg}</p>
    </Modal>,document.body)}
  </>;
}