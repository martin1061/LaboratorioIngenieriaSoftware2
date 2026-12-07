#!/usr/bin/env python3
"""Prueba de humo extremo a extremo entrando exclusivamente por el API Gateway (:8080),
con autenticacion real contra Keycloak OIDC cuando se indica --keycloak."""
import argparse
import json
import os
import time
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--gateway', default=os.getenv('GATEWAY_URL', 'http://localhost:8080'))
parser.add_argument('--token', default=os.getenv('GATEWAY_TOKEN', ''), help='Bearer JWT opcional de Keycloak')
parser.add_argument('--keycloak', default=os.getenv('KEYCLOAK_URL', ''), help='URL base de Keycloak, ej: http://localhost:8180')
parser.add_argument('--realm', default=os.getenv('KEYCLOAK_REALM', 'saberpro'))
parser.add_argument('--client-id', default=os.getenv('KEYCLOAK_CLIENT_ID', 'saberpro-api'))
parser.add_argument('--docente-user', default=os.getenv('KEYCLOAK_DOCENTE_USER', 'prof.perez'))
parser.add_argument('--docente-pass', default=os.getenv('KEYCLOAK_DOCENTE_PASS', 'Docente123*'))
parser.add_argument('--revisor-user', default=os.getenv('KEYCLOAK_REVISOR_USER', 'rev.gomez'))
parser.add_argument('--revisor-pass', default=os.getenv('KEYCLOAK_REVISOR_PASS', 'Revisor123*'))
args = parser.parse_args()


def request(method, path, body=None, token=''):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = f'Bearer {token}'
    data = None if body is None else json.dumps(body, ensure_ascii=False).encode()
    req = Request(args.gateway + path, data=data, headers=headers, method=method)
    try:
        resp = urlopen(req, timeout=15)
    except HTTPError as err:
        resp = err
    with resp:
        raw = resp.read().decode()
        return resp.status, dict(resp.headers), json.loads(raw) if raw else None


def fetch_keycloak_token(username, password):
    token_url = f'{args.keycloak.rstrip("/")}/realms/{args.realm}/protocol/openid-connect/token'
    payload = urlencode({
        'grant_type': 'password',
        'client_id': args.client_id,
        'username': username,
        'password': password,
    }).encode()
    req = Request(token_url, data=payload, headers={'Content-Type': 'application/x-www-form-urlencoded'}, method='POST')
    with urlopen(req, timeout=15) as resp:
        data = json.loads(resp.read().decode())
        return data['access_token']


def wait_health(timeout=60):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            status, _, _ = request('GET', '/actuator/health')
            if status == 200:
                return
        except (URLError, TimeoutError, ConnectionError):
            pass
        time.sleep(1)
    raise AssertionError('API Gateway no respondió saludable en /actuator/health')


wait_health()
print('1. /actuator/health -> 200 OK')

docente_token = args.token
if args.keycloak and not docente_token:
    status, _, _ = request('GET', '/api/preguntas')
    print(f'1b. GET /api/preguntas sin token -> HTTP {status}')
    assert status == 401, f'Esperado 401 sin token, recibido {status}'

    docente_token = fetch_keycloak_token(args.docente_user, args.docente_pass)
    revisor_token = fetch_keycloak_token(args.revisor_user, args.revisor_pass)

    status, _, me = request('GET', '/api/auth/me', token=docente_token)
    print(f'1c. GET /api/auth/me (docente) -> HTTP {status} | user={me.get("username")} roles={me.get("roles")}')
    assert status == 200 and me.get('authenticated') is True

    valid_preview = json.loads((ROOT / 'ejemplo-pregunta.json').read_text(encoding='utf-8'))
    status, _, forbidden = request('POST', '/api/preguntas', valid_preview, token=revisor_token)
    print(f'1d. POST /api/preguntas (revisor) -> HTTP {status}')
    assert status == 403, f'Esperado 403 para REVISOR, recibido {status}: {forbidden}'

status, headers, body = request('GET', '/api/preguntas', token=docente_token)
print(f'2. GET /api/preguntas -> HTTP {status} | X-Correlation-Id={headers.get("X-Correlation-Id")}')
assert status == 200, f'Esperado 200, recibido {status}: {body}'

valid = json.loads((ROOT / 'ejemplo-pregunta.json').read_text(encoding='utf-8'))
status, _, created = request('POST', '/api/preguntas', valid, token=docente_token)
print(f'3. POST /api/preguntas -> HTTP {status} | id={created.get("id")}')
assert status == 201, f'Esperado 201, recibido {status}: {created}'
question_id = created['id']

status, _, reviewed = request('POST', f'/api/preguntas/{question_id}/enviar-revision', token=docente_token)
print(f'4. POST /api/preguntas/{question_id}/enviar-revision -> HTTP {status}')
assert status == 202, f'Esperado 202, recibido {status}: {reviewed}'

deadline = time.monotonic() + 20
receipt = None
while time.monotonic() < deadline:
    status, _, receipt = request('GET', f'/api/revisiones/{question_id}', token=docente_token)
    if status == 200:
        break
    time.sleep(0.5)
assert status == 200, f'No llegó comprobante de revisión a través del Gateway: {status}'
print(f'5. GET /api/revisiones/{question_id} -> HTTP 200 | eventId={receipt.get("eventId")}')
print('SMOKE TEST GATEWAY COMPLETADO EXITOSAMENTE')
