package at.gv.egiz.pdfas.web.store.db;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.hibernate.Length;
import org.hibernate.annotations.UuidGenerator;

@Setter
@Getter
@Entity
@Table(name = "requests")
@Access(AccessType.FIELD)
public class Request {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.RANDOM)
	@Column(name = "id", unique = true)
	private String id;
	@Column(name = "expires", nullable = false)
	private long expires;
	@Lob
	@Column(name = "json", nullable = false, length = Length.LONG32)
	private byte @NonNull[] json;

}
