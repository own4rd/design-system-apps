# design-system-utils

Repositório de **estudos práticos** ligados a **system design**: protótipos mínimos para experimentar padrões comuns em sistemas distribuídos, armazenamento e APIs — sempre com foco didático, não em produção.

> **Em evolução:** serão acrescentados mais exemplos e notas sobre **system design** (trade-offs, diagramas, cenários). Os projetos atuais já cobrem temas como particionamento de dados e estratégias de upload de arquivos.

---

## Estrutura do repositório

| Pasta | Tema | Stack (resumo) |
|--------|------|-----------------|
| [`comparing-file-system/`](comparing-file-system/) | Upload **simples** (multipart único) × upload **em chunks** (resumível, montagem no servidor) | Spring Boot 4, Kotlin, H2, HTML/JS estático |
| [`sharding-db/`](sharding-db/) | **Sharding** no MongoDB com chave **hashed** em `_id`, cluster no Docker (config +2 shards + mongos) | MongoDB 7, Docker Compose, Node.js (Express), front estático |

Cada pasta mantém o seu próprio README com arquitetura, comandos e detalhes de API.

---

## 1. Comparing file system (`comparing-file-system/`)

Dois aplicativos Spring Boot separados que ilustram o mesmo domínio básico (post + arquivo), com abordagens diferentes:

- **`simple-file-uploa/simple-file-api`** — upload em uma única requisição `multipart` (`POST /api/posts/upload`). Caminho curto, ideal para arquivos pequenos e redes estáveis.
- **`chunk-file-api`** — fluxo em duas fases: criação do post com metadados (`POST /api/posts`) e envio sequencial de partes (`POST /api/posts/upload-chunk`), com montagem do arquivo no disco, útil para comparar **latência**, **retomada** e **uso de memória** com o modelo simples.

**Requisitos:** JDK 17+, Maven (há wrapper nos projetos).

**Executar** (em cada subprojeto, a partir da pasta que contém o `pom.xml`):

```bash
./mvnw spring-boot:run
```

Ambos usam a porta padrão **8080**; para subir os dois ao mesmo tempo, configure `server.port` em um deles (por exemplo `8081`). Detalhes dos endpoints e da página `chunk-upload.html` estão em [`comparing-file-system/chunk-file-api/README.md`](comparing-file-system/chunk-file-api/README.md).

---

## 2. Sharding com MongoDB (`sharding-db/`)

Laboratório de cluster MongoDB no Docker: replica sets de config e de dados, **mongos** como único ponto de entrada para a aplicação, coleção sharded com `{ _id: "hashed" }`, API REST e UI para inserir documentos e inspecionar **chunks** e contagem por shard.

**Requisitos:** Docker e Docker Compose v2.

**Subir o stack** (na pasta `sharding-db/`):

```bash
docker compose up -d
```

- Aplicação (API + front): [http://localhost:3000](http://localhost:3000)  
- Mongos a partir do host: `mongodb://127.0.0.1:27117` (porta escolhida para evitar conflito com MongoDB local na 27017)

Documentação completa: [`sharding-db/README.md`](sharding-db/README.md).

---

## Contribuindo / organização

- Mantenha cada demo **autocontida** na sua pasta, com README local.
- Novos tópicos de system design podem entrar como novas pastas na raiz ou como extensões dos projetos existentes, desde que o escopo continue claro e reproduzível.

---

## Licença e aviso

Código de **estudo**. Antes de reutilizar em ambientes reais, revise segurança, observabilidade, limites de tamanho, autenticação e políticas de dados.
