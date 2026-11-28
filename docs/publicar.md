# Publicar o Lastro

O Lastro roda inteiro com Docker: PostgreSQL, core-bank (Java), sentinel (Go) e o site (nginx).
Serve tanto para rodar no seu computador quanto num servidor.

## No seu computador

Precisa do Docker instalado.

```bash
cp .env.example .env
docker compose up --build
```

Abra `http://localhost:8088`. Para desligar: `docker compose down` (os dados ficam no volume
`pgdata`; `docker compose down -v` apaga tudo).

## Num servidor

Qualquer servidor Linux com Docker e uns 2 GB de memória serve.

1. Clone o repositório e copie o `.env.example` para `.env`.
2. Troque todas as senhas e o `SENTINEL_SECRET`. Use só letras e números.
3. Gere a chave dos tokens, para as sessões sobreviverem a um reinício:

   ```bash
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 | grep -v -- ----- | tr -d '\n'
   ```

   Cole o resultado em `JWT_PRIVATE_KEY` e mude `ALLOW_GENERATED_KEY` para `false`.
4. Ponha em `PUBLIC_URL` o endereço com https, por exemplo `https://lastro.seudominio.com`.
5. `docker compose up -d --build`.

### HTTPS

O cookie de renovação da sessão é `Secure`: fora do `localhost`, o site precisa de https.
O jeito mais simples é o [Caddy](https://caddyserver.com), que pega o certificado sozinho.
Com o Lastro na porta 8088, o `Caddyfile` fica assim:

```text
lastro.seudominio.com {
    reverse_proxy localhost:8088
}
```

### O que não vai para o servidor

- O `.env` nunca vai para o git; o `.gitignore` já cuida disso.
- O banco não fica exposto: só o site publica porta (8088). Java, Go e PostgreSQL conversam numa
  rede interna do Docker.
- Cada serviço usa um usuário próprio do banco; o sentinel não enxerga o schema do core-bank.

## Integração contínua

A cada push, o GitHub Actions (`.github/workflows/ci.yml`):

1. roda os testes do Java com um PostgreSQL embutido;
2. roda os testes do Go contra um PostgreSQL de verdade, incluindo o de isolamento entre schemas;
3. confere tipos, testes e build do site;
4. constrói as imagens, sobe tudo com `docker compose` e confere que o site responde e entrega a
   API pelo proxy.
