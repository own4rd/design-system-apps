package com.example.simple_file_api.controller

import com.example.simple_file_api.model.Post
import com.example.simple_file_api.repository.PostRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.util.StringUtils
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.UUID

@RestController
@RequestMapping("/api/posts")
class PostController(private val postRepository: PostRepository) {

    @Value("\${file.upload-dir}")
    private lateinit var uploadDir: String
    @PostMapping("/upload")
    fun uploadPost(
        @RequestParam("content") content: String,
        @RequestParam("file") file: MultipartFile,
    ): ResponseEntity<String> {
        println("[/api/posts/upload] Iniciando upload simples. content='$content', file='${file.originalFilename}', size=${file.size}")
        if (file.isEmpty) {
            println("[/api/posts/upload] Nenhum arquivo recebido.")
            return ResponseEntity("No file selected", HttpStatus.BAD_REQUEST)
        }

        val fileName = StringUtils.cleanPath(file.originalFilename ?: "")
        try {
            val targetLocation: Path = Paths.get(uploadDir, fileName)
            Files.copy(file.inputStream, targetLocation)

            println("[/api/posts/upload] Arquivo salvo em: $targetLocation")

            val post = Post(content = content, imagePath = targetLocation.toString())
            postRepository.save(post)

            println("[/api/posts/upload] Post salvo no banco. id=${post.id}")

            return ResponseEntity("Post uploaded and saved successfully", HttpStatus.OK)

        } catch (e: IOException) {
            println("[/api/posts/upload] ERRO ao salvar arquivo: ${e.message}")
            e.printStackTrace()
            return ResponseEntity("Failed to upload the file", HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }

    @PostMapping
    fun initUpload(@RequestBody request: InitUploadRequest): ResponseEntity<InitUploadResponse> {
        val uploadId = UUID.randomUUID().toString()
        println(
            "[/api/posts] Iniciando upload em chunks. " +
                    "content='${request.content}', fileName='${request.fileName}', totalChunks=${request.totalChunks}, uploadId='$uploadId'"
        )

        val post = Post(
            content = request.content,
            imagePath = null,
            uploadId = uploadId
        )
        postRepository.save(post)

        val response = InitUploadResponse(
            postId = post.id ?: -1L,
            uploadId = uploadId
        )

        println("[/api/posts] Post criado para upload em chunks. id=${post.id}, uploadId='$uploadId'")

        return ResponseEntity.ok(response)
    }

    @PostMapping("/upload-chunk")
    fun uploadChunk(
        @RequestParam("uploadId") uploadId: String,
        @RequestParam("chunkIndex") chunkIndex: Int,
        @RequestParam("totalChunks") totalChunks: Int,
        @RequestParam("fileName") fileName: String,
        @RequestParam("file") file: MultipartFile,
    ): ResponseEntity<String> {
        println(
            "[/api/posts/upload-chunk] Recebendo chunk " +
                    "uploadId='$uploadId', chunkIndex=$chunkIndex, totalChunks=$totalChunks, " +
                    "fileName='$fileName', chunkSize=${file.size}"
        )

        if (file.isEmpty) {
            println("[/api/posts/upload-chunk] Chunk vazio recebido.")
            return ResponseEntity("No file chunk received", HttpStatus.BAD_REQUEST)
        }

        return try {
            val post = postRepository.findByUploadId(uploadId)
                ?: run {
                    println("[/api/posts/upload-chunk] Nenhum Post encontrado para uploadId='$uploadId'")
                    return ResponseEntity("Post not found for uploadId", HttpStatus.BAD_REQUEST)
                }

            val chunksDir: Path = Paths.get(uploadDir, "chunks", uploadId)
            Files.createDirectories(chunksDir)

            val chunkPath = chunksDir.resolve("$chunkIndex.part")
            Files.copy(file.inputStream, chunkPath)
            println("[/api/posts/upload-chunk] Chunk $chunkIndex salvo em: $chunkPath")

            if (chunkIndex == totalChunks - 1) {
                println("[/api/posts/upload-chunk] Último chunk recebido. Montando arquivo final...")
                val finalFilePath: Path = Paths.get(uploadDir, fileName)
                if (Files.exists(finalFilePath)) {
                    println("[/api/posts/upload-chunk] Arquivo final já existia. Apagando: $finalFilePath")
                    Files.delete(finalFilePath)
                }

                Files.newOutputStream(
                    finalFilePath,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING
                ).use { out ->
                    for (i in 0 until totalChunks) {
                        val partPath = chunksDir.resolve("$i.part")
                        println("[/api/posts/upload-chunk] Concatenando chunk $i -> $partPath")
                        Files.newInputStream(partPath).use { input ->
                            input.copyTo(out)
                        }
                    }
                }

                println("[/api/posts/upload-chunk] Arquivo final criado em: $finalFilePath. Limpando chunks temporários...")

                Files.list(chunksDir).use { paths ->
                    paths.forEach { Files.deleteIfExists(it) }
                }
                Files.deleteIfExists(chunksDir)

                post.imagePath = finalFilePath.toString()
                postRepository.save(post)
                println("[/api/posts/upload-chunk] Post atualizado com caminho final. id=${post.id}, imagePath=${post.imagePath}")

                ResponseEntity("File uploaded in chunks and saved successfully", HttpStatus.OK)
            } else {
                println("[/api/posts/upload-chunk] Chunk $chunkIndex/$totalChunks processado. Aguardando próximos...")
                ResponseEntity("Chunk $chunkIndex received", HttpStatus.OK)
            }
        } catch (e: IOException) {
            println("[/api/posts/upload-chunk] ERRO ao processar chunk: ${e.message}")
            e.printStackTrace()
            ResponseEntity("Failed to upload file chunk", HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }
}

data class InitUploadRequest(
    val content: String,
    val fileName: String,
    val totalChunks: Int,
)

data class InitUploadResponse(
    val postId: Long,
    val uploadId: String,
)