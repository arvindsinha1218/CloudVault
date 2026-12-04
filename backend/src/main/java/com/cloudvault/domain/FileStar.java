package com.cloudvault.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "file_stars")
@IdClass(FileStar.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class FileStar {
    @Id
    private UUID userId;
    @Id
    private UUID fileId;
    private Instant createdAt = Instant.now();

    public FileStar(UUID userId, UUID fileId) {
        this.userId = userId;
        this.fileId = fileId;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private UUID userId;
        private UUID fileId;

        public Key(UUID userId, UUID fileId) {
            this.userId = userId;
            this.fileId = fileId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(k.userId, userId) && Objects.equals(k.fileId, fileId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, fileId);
        }
    }
}
