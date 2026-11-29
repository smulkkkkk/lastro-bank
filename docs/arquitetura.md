# Arquitetura do Lastro

Banco digital de demonstração com dois serviços de backend, um banco de dados e um site. Este
documento explica como as partes conversam e por que foram feitas assim.

## Visão geral

```mermaid
flowchart LR
    site["Site React<br/>(celular, tablet, PC)"]
    nginx["nginx<br/>mesma origem"]
    core["core-bank<br/>Java 25 + Spring Boot"]
    sentinel["sentinel<br/>Go"]
    pg[("PostgreSQL 18<br/>schema core | schema sentinel")]
    ext["APIs externas<br/>Banco Central, cotações, notícias"]
    claude["API do Claude"]
    n8n["n8n<br/>WhatsApp"]

    site --> nginx
    nginx -- "/api" --> core
    nginx -- "/live (SSE)" --> sentinel
    core -- "análise de Pix e avisos<br/>HTTP assinado (HMAC)" --> sentinel
    sentinel -- "chave pública (JWKS)" --> core
    core --> pg
    sentinel --> pg
    core --> ext
    core --> claude
    core --> n8n
```

| Parte | Responsabilidade | Não faz |
|---|---|---|
| **core-bank** (Java) | Contas, razão contábil, Pix, cartões, crédito, caixinhas, investimentos, boleto, bolhas, Open Finance, chat | Decidir se um Pix é fraude |
| **sentinel** (Go) | Nota de risco dos Pix, avisos ao vivo para o site | Mexer em dinheiro; nem tem permissão no schema do core |
| **PostgreSQL** | Fonte da verdade, com as regras do razão garantidas por triggers | — |
| **Site** (React) | Telas, sessão em memória, avisos por Server-Sent Events | Guardar token em armazenamento do navegador |

## Razão contábil de partidas dobradas

Todo dinheiro se move por lançamentos: cada transação tem débitos e créditos que somam zero. O
saldo de uma conta é consequência dos lançamentos, nunca editado direto.

O banco garante isso sozinho, mesmo contra um bug no Java:

- lançamentos são só de inclusão (trigger recusa `UPDATE`, `DELETE` e `TRUNCATE`);
- o saldo só muda por lançamento (trigger recusa alteração direta);
- ao fim de cada transação, a soma de cada lançamento precisa ser zero (trigger adiado);
- contas de cliente não ficam negativas além do limite.

O Java trava as contas sempre em ordem de id antes de lançar: duas transferências cruzadas entre as
mesmas contas não entram em deadlock.

## Um Pix, do clique ao aviso

```mermaid
sequenceDiagram
    autonumber
    participant S as Site
    participant C as core-bank
    participant DB as PostgreSQL
    participant G as sentinel

    S->>C: POST /pix/transfers (Idempotency-Key)
    C->>DB: reserva o valor + grava pedido na outbox (mesma transação)
    C-->>S: PENDING
    loop worker, SKIP LOCKED
        C->>G: POST /v1/analyses (assinado com HMAC)
        G->>DB: histórico do próprio schema
        G-->>C: nota, decisão, motivos
    end
    alt aprovado
        C->>DB: lança no razão + avisos na outbox
    else revisão
        C->>DB: mantém a reserva até um analista decidir (até 24 h)
    else recusado
        C->>DB: devolve a reserva + aviso
    end
    C->>G: POST /v1/events (aviso assinado)
    G-->>S: Server-Sent Events: "Pix recebido"
```

Pontos que valem a pena olhar no código:

- **Outbox transacional.** O pedido de análise e os avisos são gravados na mesma transação que os
  causou. Se a transação desfaz, nada sai; se o sentinel está fora, o worker tenta de novo com espera
  crescente e cancela o Pix em 10 minutos.
- **Decisão idempotente.** Uma resposta atrasada não ressuscita um Pix já cancelado: a decisão
  confere o estado atual com a linha travada.
- **Contrato entre os serviços.** Os dois lados testam os mesmos arquivos de exemplo em
  [contracts/](../contracts/README.md), inclusive um vetor fixo da assinatura HMAC.

## Segurança

| Decisão | Por quê |
|---|---|
| Senha com Argon2id | Resistente a ataque com GPU |
| Token de acesso RS256 de 15 minutos, só em memória no site | Um script injetado não encontra o token no `localStorage` |
| Renovação por cookie `HttpOnly`, `Secure`, `SameSite=Strict`, que vale uma vez | Reuso de um token de renovação derruba a família inteira (detecção de roubo) |
| Site, API e avisos na mesma origem (nginx) | O cookie estrito funciona sem CORS aberto |
| Sentinel confere o token pela chave pública e só aceita RS256 | Recusa `alg: none` e confusão de algoritmo com HMAC |
| Usuário de banco separado por serviço | O sentinel não lê nem escreve no schema do core; há teste que prova |
| Chamadas entre serviços assinadas com HMAC e horário | Pedido capturado não pode ser repetido depois de 5 minutos |
| Erros no formato problem+json com `traceId` | Nada de stack trace para o cliente; o mesmo id aparece nos logs |
| Chaves de API e segredos só em variáveis de ambiente | Nada sensível no repositório |

## Concorrência e idempotência

Todo pedido que move dinheiro aceita uma `Idempotency-Key`: repetir devolve o mesmo resultado,
e a mesma chave para um pedido diferente dá conflito. As disputas (Pix simultâneos, o mesmo boleto
pago por duas pessoas, duas trocas de bolhas) têm testes que **garantem** a disputa: seguram uma
trava no banco até todas as tarefas estarem paradas nela, em vez de torcer para as threads coincidirem.

## Testes

| Onde | O que roda |
|---|---|
| core-bank | 211 testes, a maioria de integração contra um PostgreSQL de verdade embutido (sem Docker) |
| sentinel | Regras, API, assinatura, autenticação e store contra PostgreSQL |
| site | Tipos, testes de unidade e um script que tira capturas em celular, tablet e PC e confere estouro de largura e vazamento de valores com o olho fechado |
| CI | Os três acima a cada push, mais o build das imagens e um `docker compose up` de verdade |

Além disso, as etapas foram conferidas com **sabotagem**: estragar o código de propósito numa cópia
e ver os testes falharem. Teste que não pega o defeito que deveria pegar foi reescrito.

## Escolhas e o que foi deixado de fora

- **Dois serviços em vez de um.** O antifraude em Go mostra uma fronteira real: outra linguagem,
  outro usuário de banco, contrato versionado e falha isolada. Um monólito seria mais simples; a
  divisão está aqui de propósito, para demonstrar como fazer bem.
- **JdbcClient em vez de JPA.** As regras de dinheiro dependem de travas e SQL explícitos; esconder
  isso atrás de um ORM dificultaria ver o que está acontecendo.
- **Avisos ao vivo por SSE, não WebSocket.** O fluxo é só do servidor para o site, e SSE reconecta
  sozinho com `Last-Event-ID`.
- **Hub de avisos em memória.** Com mais de uma instância do sentinel, quem perde o aviso ao vivo
  recebe na reconexão. Para escalar de verdade, o próximo passo seria `LISTEN/NOTIFY` do PostgreSQL.
- **Limite de tentativas em memória.** Vale por instância; em produção iria para um armazenamento
  compartilhado.
