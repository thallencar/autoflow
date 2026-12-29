import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate } from 'k6/metrics';

const falhasTecnicas = new Rate('falhas_tecnicas');
const BASE_URL = __ENV.BASE_URL || 'http://host.docker.internal:8080';
const LOGIN = __ENV.K6_LOGIN;
const PASSWORD = __ENV.K6_PASSWORD;
const CLIENT_ID = __ENV.K6_CLIENT_ID;
const VEICULOS = JSON.parse(__ENV.K6_VEHICLES_JSON || '[]');

if (!LOGIN || !PASSWORD || !CLIENT_ID || !Array.isArray(VEICULOS) || VEICULOS.length === 0) {
    throw new Error('Configure BASE_URL, K6_LOGIN, K6_PASSWORD, K6_CLIENT_ID e K6_VEHICLES_JSON no ambiente do k6.');
}

export const options = {
    stages: [
        { duration: '20s', target: 5 },
        { duration: '40s', target: 5 },
        { duration: '10s', target: 0 },
    ],
    thresholds: {
        http_req_duration: ['p(95)<2500'],
        http_req_failed: ['rate<0.05'],
        falhas_tecnicas: ['rate<0.05'],
    },
};

export default function () {
    const loginPayload = JSON.stringify({
        login: LOGIN,
        senha: PASSWORD,
    });

    const loginRes = http.post(`${BASE_URL}/auth/login`, loginPayload, {
        headers: { 'Content-Type': 'application/json' },
    });

    const loginOk = check(loginRes, {
        'login retorna HTTP 200': (response) => response.status === 200,
    });
    falhasTecnicas.add(!loginOk);
    if (!loginOk) {
        sleep(1);
        return;
    }

    const token = loginRes.json('token');
    if (typeof token !== 'string' || token.length === 0) {
        falhasTecnicas.add(true);
        return;
    }

    const headers = {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${token}`,
    };

    const indexVeiculo = (__VU - 1 + __ITER) % VEICULOS.length;
    const veiculoSelecionado = VEICULOS[indexVeiculo];
    if (!veiculoSelecionado || !veiculoSelecionado.id) {
        falhasTecnicas.add(true);
        return;
    }

    const payload = JSON.stringify({
        dsRelatoCliente: 'Revisão 150000 km.',
        stTermoAceito: true,
        dtAceiteTermo: '2026-08-30T10:00:00',
        nrKmEntrada: 150000,
        idCliente: CLIENT_ID,
        idVeiculo: veiculoSelecionado.id,
    });

    const res = http.post(`${BASE_URL}/ordens-servico?agendamento=true`, payload, {
        headers,
        responseCallback: http.expectedStatuses(201, 400),
    });

    const eErroTecnico = res.status !== 201 && res.status !== 400;
    falhasTecnicas.add(eErroTecnico);

    check(res, {
        'status is 201 or business-rule 400': (response) =>
            response.status === 201 || response.status === 400,
    });

    sleep(1);
}
