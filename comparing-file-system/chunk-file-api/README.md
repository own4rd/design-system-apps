## Chunk File API (Study Purpose Only)

Este projeto é um **exemplo didático** de como implementar upload de arquivos em **chunks** usando **Spring Boot (Kotlin)** no backend e uma página simples em **HTML/CSS/JS** no frontend.

![Exemplo da tela de upload](docs/sample.png)

> **Atenção:** código de estudo. Não use em produção sem revisar segurança, validação, autenticação e tratamento de erros.

---

### Visão geral

- **Backend**:
  - API REST em Spring Boot.
  - Persistência em banco H2 usando `Post` como entidade principal.
  - Suporte a:
    - Upload simples (`/api/posts/upload`).
    - Upload em chunks com duas etapas: JSON + arquivos.
- **Frontend**:
  - Página estática `chunk-upload.html` servida pelo próprio Spring Boot.
  - Faz o fluxo completo de criação de post + envio dos chunks, com barra de progresso e log visual.

---

### Modelo `Post`

Entidade principal mapeada em `Post.kt`:

- **`id: Long?`** – identificador do post.
- **`content: String`** – descrição/texto do post.
- **`imagePath: String?`** – caminho absoluto do arquivo salvo no sistema de arquivos.
- **`uploadId: String?`** – identificador lógico usado para associar os chunks ao post.

O repositório `PostRepository` expõe, além de `JpaRepository`, um método auxiliar:

- **`findByUploadId(uploadId: String): Post?`** – busca o post associado àquele upload em chunks.

---

### Configuração de upload de arquivos

No `application.properties`:

- **`file.upload-dir=/tmp/uploads`** – diretório base onde os arquivos finais e temporários são gravados.
- Propriedades do Spring para habilitar multipart:
  - `spring.servlet.multipart.enabled=true`
  - `spring.servlet.multipart.max-file-size=10MB`
  - `spring.servlet.multipart.max-request-size=10MB`

> Para testar outros diretórios, altere `file.upload-dir` conforme sua máquina (por exemplo, uma pasta do projeto).

---

### Endpoints principais

#### 1. Upload simples (não chunked)

- **Rota**: `POST /api/posts/upload`
- **Tipo**: `multipart/form-data`
- **Campos**:
  - `content` – texto/descrição do post.
  - `file` – arquivo completo (sem chunk).
- **Fluxo**:
  1. Valida se existe arquivo.
  2. Copia o arquivo diretamente para `file.upload-dir`.
  3. Cria e salva um `Post` com `imagePath` apontando para o arquivo final.
  4. Retorna uma mensagem textual de sucesso ou erro.

Este endpoint é útil como comparação com o fluxo em chunks.

#### 2. Início de upload em chunks (JSON)

- **Rota**: `POST /api/posts`
- **Tipo**: `application/json`
- **Body**:
  ```json
  {
    "content": "descrição do post",
    "fileName": "arquivo.ext",
    "totalChunks": 5
  }
  ```
- **Resposta**:
  ```json
  {
    "postId": 1,
    "uploadId": "uuid-gerado"
  }
  ```
- **Responsabilidade**:
  - Gerar um **`uploadId`** (UUID).
  - Criar o `Post` com:
    - `content` informado.
    - `imagePath = null` (ainda não temos o arquivo final).
    - `uploadId` associado.
  - Devolver `postId` e `uploadId` para o cliente.

> Este passo separa os **dados do post (JSON)** da **transmissão do arquivo em partes**, o que é bem comum em arquiteturas mais robustas.

#### 3. Upload de chunk

- **Rota**: `POST /api/posts/upload-chunk`
- **Tipo**: `multipart/form-data`
- **Campos**:
  - `uploadId` – o obtido no passo anterior.
  - `chunkIndex` – índice do chunk (começa em `0`).
  - `totalChunks` – número total de chunks para aquele arquivo.
  - `fileName` – nome original do arquivo.
  - `file` – o pedaço do arquivo correspondente ao `chunkIndex`.

- **Fluxo interno**:
  1. Localiza o `Post` pelo `uploadId` (`findByUploadId`).
  2. Garante a existência de um diretório temporário:
     - `file.upload-dir/chunks/{uploadId}`.
  3. Salva cada chunk como `{chunkIndex}.part`.
  4. Quando `chunkIndex == totalChunks - 1`:
     - Abre um arquivo final em `file.upload-dir/{fileName}`.
     - Lê todos os `.part` em ordem (`0` até `totalChunks-1`) e concatena no arquivo final.
     - Remove os arquivos temporários e a pasta de chunks.
     - Atualiza o `Post` com `imagePath` apontando para o arquivo final.

Esse formato ilustra um padrão típico de upload resiliente, em que o backend só “fecha” o upload quando todas as partes chegaram.

---

### Página de exemplo: `chunk-upload.html`

Local: `src/main/resources/static/chunk-upload.html`.

Quando a aplicação Spring Boot está rodando, você acessa em:

- `http://localhost:8080/chunk-upload.html`

**Principais comportamentos da página:**

- Campo de texto para `content` (descrição do post).
- Área de drag & drop / seleção de arquivo.
- Barra de progresso mostrando:
  - Percentual total.
  - Bytes enviados vs tamanho total.
  - Chunks enviados vs total.
- Log lateral mostrando:
  - Requisição JSON `POST /api/posts`.
  - Cada chamada `POST /api/posts/upload-chunk` com índice e resposta.

**Fluxo que o JavaScript implementa:**

1. Calcula o tamanho dos chunks (1 MB por padrão).
2. Envia primeiro o JSON para `POST /api/posts`.
3. Lê `uploadId` e `postId` da resposta.
4. Fatia o arquivo em chunks (`file.slice(...)`) e envia um a um para `POST /api/posts/upload-chunk`.
5. Atualiza a UI a cada resposta de chunk e finaliza com mensagem de sucesso/erro.

---

### Como executar o projeto localmente

Requisitos:

- JDK 17+ instalado.
- Maven wrapper incluso no projeto.

Passos:

1. No diretório raiz do projeto, rode:
   ```bash
   ./mvnw spring-boot:run
   ```
2. Acesse:
   - **Página de upload em chunks**: `http://localhost:8080/chunk-upload.html`
   - (Opcional) **Console H2**: `http://localhost:8080/h2-console`

---

### Pontos importantes para estudo

- **Separação JSON × arquivo**:
  - Primeiro persistimos os dados do post e geramos um `uploadId`.
  - Depois, usamos o `uploadId` para associar os chunks àquele registro.

- **Montagem do arquivo no backend**:
  - Cada chunk é salvo com um nome previsível (`{chunkIndex}.part`).
  - O backend controla a ordem de concatenação, o que evita depender do navegador.

- **Uso de diretórios temporários**:
  - Pasta específica por upload (`chunks/{uploadId}`).
  - Limpeza das partes após o arquivo final ser montado.

- **Observabilidade simples com logs**:
  - `println` no controller para entender o fluxo de ponta a ponta (entradas, caminhos de arquivo, erros).

- **Limitações propositalmente não tratadas** (por ser estudo):
  - Sem autenticação/autorização.
  - Sem validações avançadas de tipo/tamanho/virus scan.
  - Sem reenvio automático de chunks perdidos.

Use este projeto como base para entender o conceito de upload em chunks e depois evoluir para uma solução mais robusta em um ambiente real.

