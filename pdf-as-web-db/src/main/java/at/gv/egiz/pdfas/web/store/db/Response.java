package at.gv.egiz.pdfas.web.store.db;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.hibernate.Length;
import org.hibernate.annotations.UuidGenerator;

@Setter
@Getter
@Entity
@Table(name = "response")
@Access(AccessType.FIELD)
public class Response {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.RANDOM)
	@Column(name = "id", unique = true)
	private String id;
	@Column(name = "expires", nullable = false)
	private long expires;
	@Lob
	@Column(name = "signedResponse", nullable = false, length = Length.LONG32)
	private byte @NonNull[] signedResponse;


}
