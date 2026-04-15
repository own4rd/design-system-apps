# Estudo de sharding com MongoDB (hash no `_id`)

Projeto mínimo para aprender **sharding** no MongoDB: cluster no Docker (config server, dois shards, **mongos**), coleção particionada com **chave hashed em `_id`**, API em **Node.js + Express** e um **front simples** para inserir dados e enxergar a distribuição de **chunks** entre os shards.

## O que é sharding aqui

O **mongos** é o ponto de entrada: a aplicação **nunca** conecta direto nos `mongod` dos shards. O cluster divide a coleção `shardDemo.items` em **chunks** (faixas de valores da chave de shard). Com **`{ _id: "hashed" }`**, o MongoDB aplica uma função de hash ao `_id` e decide em qual chunk (e portanto em qual shard) o documento fica. Assim a carga tende a se **espalhar** entre os shards, diferente de range sharding em um campo monotônico (ex.: data crescente), que pode concentrar escritas.

Neste demo cada insert gera um **`ObjectId`** novo; o hash desse `_id` determina o destino. Com muitos inserts, você vê vários chunks e contagem por shard na API/UI.

## Arquitetura no Docker

```mermaid
flowchart LR
  subgraph clients [Cliente]
    Browser[Navegador]
    App[Express :3000]
  end
  subgraph routing [Roteamento]
    Mongos[mongos]
  end
  subgraph meta [Metadados]
    Config[configReplSet\nmongo-config]
  end
  subgraph data [Dados]
    S1[shard1rs\nmongo-shard1]
    S2[shard2rs\nmongo-shard2]
  end
  Browser --> App
  App --> Mongos
  Mongos --> Config
  Mongos --> S1
  Mongos --> S2
```

| Serviço         | Papel |
|-----------------|--------|
| `mongo-config`  | Replica set **config** (`configReplSet`) — armazena metadados do cluster |
| `mongo-shard1`  | Replica set **shard1rs** — um dos shards de dados |
| `mongo-shard2`  | Replica set **shard2rs** — outro shard de dados |
| `mongo-router`  | **mongos** — roteia operações para o shard certo |
| `init-replicas` | Job único: inicia os replica sets (config + dois shards) antes do mongos |
| `init-cluster`  | Job único: `addShard`, `enableSharding`, `shardCollection` com hash |
| `app`           | API + front estático |


## Ordem de inicialização

1. Sobem `mongo-config`, `mongo-shard1` e `mongo-shard2`.
2. **`init-replicas`** espera os três e executa `rs.initiate` em cada um (idempotente na prática: se já houver estado, segue).
3. Sobe **`mongo-router`** (mongos), que depende do término bem-sucedido de `init-replicas`.
4. Quando o mongos fica **healthy**, **`init-cluster`** adiciona os dois shards, habilita sharding no banco `shardDemo` e executa `sh.shardCollection("shardDemo.items", { _id: "hashed" })`.
5. A **`app`** só sobe depois que `init-cluster` termina com sucesso e o mongos continua saudável.

## Requisitos

- Docker e Docker Compose v2 (plugin `docker compose`)

## Como subir tudo

Na raiz do repositório:

```bash
docker compose up -d
```

Na primeira execução as imagens são baixadas e o build da app roda; pode levar alguns minutos.

### Portas

| O quê        | Onde |
|--------------|------|
| Front + API  | [http://localhost:3000](http://localhost:3000) |
| **mongos** (do host) | `mongodb://127.0.0.1:27117` |

A porta **27117** é mapeada para o mongos **de propósito**: muitas máquinas já têm MongoDB na **27017**; assim evita conflito. Dentro da rede Docker a app usa `mongodb://mongo-router:27017`.

### Parar e remover containers

```bash
docker compose down
```

Para apagar também os volumes (dados do cluster) e começar do zero:

```bash
docker compose down -v
```

## Aplicação (Express)

- **Runtime:** Node 22 (imagem Alpine no Docker), módulos ES (`"type": "module"`).
- **Driver:** `mongodb` oficial.
- **Front:** HTML/CSS/JS estático em `server/public/`.

### Variáveis de ambiente

| Variável | Padrão (fora do Compose) | No Compose |
|------------------|---------------------------|------------|
| `MONGODB_URI`    | `mongodb://127.0.0.1:27017` | `mongodb://mongo-router:27017` |
| `DB_NAME`        | `shardDemo`               | igual |
| `COLLECTION_NAME`| `items`                   | igual      |
| `PORT`           | `3000`                    | igual      |

### API REST

| Método | Rota | Descrição |
|--------|------|-----------|
| `GET`  | `/api/health` | Ping no cluster via mongos |
| `POST` | `/api/items` | Corpo JSON opcional: `{ "label", "note" }`. Insere um documento com `_id` gerado (`ObjectId`) |
| `POST` | `/api/items/bulk` | Corpo: `{ "count": N }` com `N` entre 1 e 500. Insere vários documentos de uma vez |
| `GET`  | `/api/items?limit=30` | Lista os últimos documentos (máx. 100) |
| `GET`  | `/api/stats` | Total exato (`countDocuments`), **`perShard`**: chunks + **documentos por shard** (`$collStats`), metadados dos shards |
| `GET`  | `/api/explain/:id` | `explain` de `find` por `_id` (hex de `ObjectId`) |

O endpoint `/api/stats` usa `config.collections` (UUID no MongoDB 7) e `config.chunks` para contar **chunks** por shard; em paralelo roda `aggregate([{ $collStats: { storageStats: {} } }])` na coleção via **mongos**, que devolve **um resultado por shard** com `storageStats.count` (documentos armazenados naquele shard). A soma dos documentos por shard coincide com o total da coleção, salvo situações raras (ex.: órfãos em migração).

### Rodar só o servidor na máquina (mongos no Docker)

Com o Compose já no ar:

```bash
cd server
npm install
MONGODB_URI=mongodb://127.0.0.1:27117 npm start
```

### Rebuild só da imagem da API

Evita reencadear os jobs de init desnecessariamente:

```bash
docker compose up --build -d --no-deps app
```

## Interface web

<p align="center"><img src="./docs/sample.png" alt="Interface"/></p>

Em [http://localhost:3000](http://localhost:3000):

- Formulário para inserir **um** documento.
- Campo numérico + botão para **lote** (vários inserts).
- Painel **distribuição por shard** (chunks e documentos) alimentado por `/api/stats`.
- Lista dos últimos documentos.

Recomendação: após subir o stack, use **inserção em lote** (por exemplo 80–200 documentos) e clique em **Atualizar stats**; você deve ver chunks em **shard1rs** e **shard2rs**.

## Estrutura de pastas

```
sharding-db/
├── docker-compose.yml
├── README.md
├── docs/
│   └── sample.png
├── scripts/
│   ├── init-replicas.sh   # rs.initiate no config e nos dois shards
│   └── init-cluster.sh    # addShard + enableSharding + shardCollection hashed
└── server/
    ├── Dockerfile
    ├── package.json
    ├── src/
    │   └── index.js       # Express + rotas API
    └── public/            # Front estático
        ├── index.html
        ├── styles.css
        └── app.js
```

## Conferir no shell (opcional)

Com o cluster no ar, abra o shell no container do **mongos** (o nome pode variar; confira com `docker compose ps`):

```bash
docker compose exec mongo-router mongosh
```

Exemplos dentro do `mongosh`:

```javascript
sh.status()
use shardDemo
db.items.getIndexes()
db.items.countDocuments()
```

## Problemas comuns

- **Porta 27117 em uso:** altere o mapeamento em `docker-compose.yml` (`"27117:27017"` → outra porta livre) e use a mesma em `MONGODB_URI` ao rodar o Node no host.
- **Porta 3000 em uso:** defina `ports: "3001:3000"` no serviço `app` ou exporte `PORT` conforme necessário.
- **Init falhou após mudanças manuais no cluster:** `docker compose down -v` e suba de novo (apaga dados locais do demo).
- **`chunksPerShard` vazio com poucos dados:** o cluster pode ainda não ter metadados visíveis como você espera; insira um lote maior e aguarde alguns segundos antes de atualizar as estatísticas.

## Referências

- [Sharding no MongoDB](https://www.mongodb.com/docs/manual/sharding/)
- [Hashed sharding](https://www.mongodb.com/docs/manual/core/hashed-sharding/)
- [mongos](https://www.mongodb.com/docs/manual/reference/program/mongos/)
