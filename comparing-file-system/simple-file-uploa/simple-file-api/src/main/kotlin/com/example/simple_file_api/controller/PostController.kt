package com.example.simple_file_api.controller

import ch.qos.logback.core.util.StringUtil
import com.example.simple_file_api.model.Post
import com.example.simple_file_api.repository.PostRepository
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.util.StringUtils
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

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
        if (file.isEmpty) {
            return ResponseEntity("No file selected", HttpStatus.BAD_REQUEST)
        }

        val fileName = StringUtils.cleanPath(file.originalFilename ?: "")
        try {
            val targetLocation: Path = Paths.get(uploadDir, fileName)
            Files.copy(file.inputStream, targetLocation)

            // Create a Post object and save it to the database
            val post = Post(content = content, imagePath = targetLocation.toString())
            postRepository.save(post)

            return ResponseEntity("Post uploaded and saved successfully", HttpStatus.OK)

        } catch (e: IOException) {
            e.printStackTrace()
            return ResponseEntity("Failed to upload the file", HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }
}