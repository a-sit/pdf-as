package at.gv.egiz.pdfas.web.store.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import org.hibernate.Length;

@Entity
@Table(name = "http_sessions", indexes = @Index(name = "http_sessions_expiry", columnList = "expires"))
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class HttpSessionEntry {
    @Id
    private @NonNull String id;
    @Column(nullable = false)
    private long expires;
    @Lob
    @Column(nullable = false, length = Length.LONG32)
    private byte @NonNull[] json;
}
