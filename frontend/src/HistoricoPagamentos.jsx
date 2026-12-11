import { useEffect, useState } from 'react';
import { agendamentosApi } from './services/api';

const dataCuiaba = new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Cuiaba', dateStyle: 'short' });
const horaCuiaba = new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Cuiaba', timeStyle: 'medium' });

export default function HistoricoPagamentos({ ciclos }) {
  const [filtros, setFiltros] = useState({ busca: '', cicloId: '', inicio: '', fim: '', pagina: 0 });
  const [resultado, setResultado] = useState(null);
  const [erro, setErro] = useState('');
  const periodoInvalido = filtros.inicio && filtros.fim && filtros.inicio > filtros.fim;

  useEffect(() => {
    if (periodoInvalido) return;
    const controller = new AbortController();
    const parametros = Object.fromEntries(Object.entries(filtros).filter(([, valor]) => valor !== ''));
    agendamentosApi.historico(parametros, controller.signal).then((dados) => {
      if (!controller.signal.aborted) setResultado(dados);
    }).catch((e) => {
      if (!controller.signal.aborted) setErro(e.message);
    });
    return () => controller.abort();
  }, [filtros, periodoInvalido]);

  function alterarFiltro(campo, valor) {
    setResultado(null);
    setErro('');
    setFiltros((atuais) => ({ ...atuais, pagina: 0, [campo]: valor }));
  }

  const pagina = resultado?.page;

  return (
    <section className="painel historico-pagamentos" aria-label="Consulta de pagamentos">
      <div className="filtros-historico">
        <label>Nome ou apelido
          <input type="search" placeholder="Pesquisar" value={filtros.busca}
            onChange={(e) => alterarFiltro('busca', e.target.value)} />
        </label>
        <label>Ciclo
          <select value={filtros.cicloId} onChange={(e) => alterarFiltro('cicloId', e.target.value)}>
            <option value="">Todos os ciclos</option>
            {ciclos.map((ciclo) => <option key={ciclo.id} value={ciclo.id}>{ciclo.nome}</option>)}
          </select>
        </label>
        <label>Data inicial
          <input type="date" value={filtros.inicio} onChange={(e) => alterarFiltro('inicio', e.target.value)} />
        </label>
        <label>Data final
          <input type="date" value={filtros.fim} onChange={(e) => alterarFiltro('fim', e.target.value)} />
        </label>
      </div>
      {periodoInvalido ? <p role="alert">A data inicial deve ser anterior ou igual à data final.</p>
        : erro ? <p className="erro-historico" role="alert">{erro}</p>
        : !resultado ? <p role="status">Carregando pagamentos…</p>
        : resultado.content.length === 0 ? <div className="vazio" role="status">
          {filtros.busca.trim() || filtros.cicloId || filtros.inicio || filtros.fim
            ? 'Nenhum pagamento encontrado para os filtros selecionados.'
            : 'Nenhum pagamento registrado até o momento'}
        </div>
        : <>
          <div className="tabela-historico" role="region" aria-label="Pagamentos confirmados" tabIndex={0}>
            <table aria-label="Histórico de pagamentos">
              <thead><tr>
                <th scope="col">Nome do usuário</th>
                <th scope="col">Apelido</th>
                <th scope="col">Data do pagamento</th>
                <th scope="col">Horário do pagamento</th>
                <th scope="col">Ciclo</th>
                <th scope="col">Status</th>
              </tr></thead>
              <tbody>{resultado.content.map((registro) => {
                const confirmacao = registro.confirmadoEm ? new Date(registro.confirmadoEm) : null;
                return <tr key={registro.id}>
                  <td>{registro.nome || '—'}</td>
                  <td>{registro.apelido || '—'}</td>
                  <td>{confirmacao ? <time dateTime={registro.confirmadoEm}>{dataCuiaba.format(confirmacao)}</time> : 'Não registrada'}</td>
                  <td>{confirmacao ? horaCuiaba.format(confirmacao) : 'Não registrado'}</td>
                  <td>{registro.ciclo}</td>
                  <td><span className="estado pago">Pago</span></td>
                </tr>;
              })}</tbody>
            </table>
          </div>
          {pagina.totalPages > 1 && <div className="paginacao-historico" aria-label="Paginação">
            <button disabled={pagina.number === 0} onClick={() => alterarFiltro('pagina', pagina.number - 1)}>Anterior</button>
            <span aria-live="polite">Página {pagina.number + 1} de {pagina.totalPages}</span>
            <button disabled={pagina.number + 1 >= pagina.totalPages} onClick={() => alterarFiltro('pagina', pagina.number + 1)}>Próxima</button>
          </div>}
        </>}
    </section>
  );
}
