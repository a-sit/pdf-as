package at.gv.egiz.pdfas.web.store.db;

import java.util.Date;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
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
	@Column(name = "created", nullable = false)
	private Date created;
	@Lob
	@Column(name = "json", nullable = false)
	private byte[] json;

}
