package at.gv.egiz.pdfas.web.store.db;

import java.util.Date;

import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.web.store.RequestStoreJson;
import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import org.hibernate.annotations.GenericGenerator;

@Entity
@Table(name = "response")
@Access(AccessType.FIELD)
public class Response {

	@Id
	@GeneratedValue(generator = "uuid")
	@GenericGenerator(name = "uuid", strategy = "uuid2")
	@Column(name = "id", unique = true)
	private String id;
	@Column(name = "created", nullable = false)
	private Date created;
	@Lob
	@Column(name = "signedResponse", nullable = false)
	private byte[] signedResponse;

	public String getId() {
		return this.id;
	}

	public void setId(String uuid) {
		this.id = uuid;
	}
	
	public Date getCreated() {
		return this.created;
	}

	public void setCreated(Date created) {
		this.created = created;
	}
	
	public PdfasSignResponse getSignedResponse() {
		return signedResponse == null ? null : RequestStoreJson.deserialize(signedResponse, PdfasSignResponse.class);
	}

	public void setSignedResponse(PdfasSignResponse signResponse) {
		this.signedResponse = RequestStoreJson.serialize(signResponse);
	}
	
	
}
