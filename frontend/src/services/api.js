const API_URL = (import.meta.env.VITE_API_URL || window.location.origin).replace(/\/$/, '');

let csrf;
export async function request(path, options = {}) {
  const response = await fetch(`${API_URL}${path}`, {
    ...options, credentials: 'include', cache: 'no-store',
    headers: {...options.headers, ...(options.method ? {'X-CSRF-TOKEN': csrf} : {})}
  }).catch(() => { throw new Error('Não foi possível conectar ao servidor.'); });
  if (response.status === 401 || response.status === 403) {
    location.replace('/login');
    throw new Error('Sessão encerrada.');
  }
  if (response.status === 204) return null;
  const body = await response.json().catch(() => null);
  if (!response.ok) throw new Error(body?.mensagem || body?.message || `Erro ${response.status} ao comunicar com a API.`);
  if (body?.csrf) csrf = body.csrf;
  return body;
}

const json = (method, data) => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(data),
});

export const fotoCompleta = (fotoUrl) => fotoUrl ? new URL(fotoUrl, `${API_URL}/`).toString() : null;

export const pessoasApi = {
  listar: () => request('/pessoas'),
  criar: (dados) => request('/pessoas', json('POST', dados)),
  atualizar: (id, dados) => request(`/pessoas/${id}`, json('PUT', dados)),
  excluir: (id) => request(`/pessoas/${id}`, { method: 'DELETE' }),
  enviarFoto: (id, arquivo) => {
    const formData = new FormData();
    formData.append('foto', arquivo);
    return request(`/pessoas/${id}/foto`, { method: 'POST', body: formData });
  },
};

export const ciclosApi = {
  listar: () => request('/ciclos'),
  buscar: (id) => request(`/ciclos/${id}`),
  criar: (dados) => request('/ciclos', json('POST', dados)),
  participantes: (id) => request(`/ciclos/${id}/participantes`),
  adicionarParticipante: (id, pessoaId) => request(`/ciclos/${id}/participantes`, json('POST', { pessoaId })),
  moverParticipante: (cicloId, participanteId, direcao) =>
    request(`/ciclos/${cicloId}/participantes/${participanteId}/ordem?direcao=${direcao}`, { method: 'PATCH' }),
};

export const agendamentosApi = {
  historico: (filtros, signal) => request(`/agendamentos/historico?${new URLSearchParams(filtros)}`, { signal }),
  listarPorCiclo: (cicloId) => request(`/agendamentos/ciclo/${cicloId}`),
  gerar: (cicloId) => request(`/agendamentos/gerar/${cicloId}`, { method: 'POST' }),
  pagar: (id) => request(`/agendamentos/${id}/pagar`, { method: 'PUT' }),
  adiar: (id) => request(`/agendamentos/${id}/adiar`, { method: 'PUT' }),
};

export const post = (path, body = {}) => request(path, json('POST', body));
export async function logout() {
  const area = location.pathname.split('/')[1];
  await post('/'+area+'/logout');
  location.replace('/login');
}
