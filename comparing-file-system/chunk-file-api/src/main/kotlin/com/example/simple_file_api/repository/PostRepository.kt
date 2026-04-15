package com.example.simple_file_api.repository

import com.example.simple_file_api.model.Post
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface PostRepository: JpaRepository<Post, Long> {
    fun findByUploadId(uploadId: String): Post?
}