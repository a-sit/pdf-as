package at.gv.egiz.pdfas.web.store.db;

import java.util.Date;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.pdfas.web.store.RequestStoreJson;
import jakarta.persistence.*;

import org.hibernate.annotations.GenericGenerator;

@Entity
@Table(name = "requests")
@Access(AccessType.FIELD)
public class Request {

	@Id
	@GeneratedValue(generator = "uuid")
	@GenericGenerator(name = "uuid", strategy = "uuid2")
	@Column(name = "id", unique = true)
	private String id;
	@Column(name = "created", nullable = false)
	private Date created;
	@Lob
	@Column(name = "signRequest", nullable = false)
	private byte[] signRequest;
	@Lob
	@Column(name = "statisticEvent", nullable = false)
	private byte[] statisticEvent;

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
	
	public PdfasSignRequest getSignRequest() {
		return signRequest == null ? null : RequestStoreJson.deserialize(signRequest, PdfasSignRequest.class);
	}

	public void setSignRequest(PdfasSignRequest signRequest) {
		this.signRequest = RequestStoreJson.serialize(signRequest);
	}

	public StatisticEvent getStatisticEvent() {
		return statisticEvent == null ? null : RequestStoreJson.deserialize(statisticEvent, StatisticEvent.class);
	}

	public void setStatisticEvent(StatisticEvent statisticEvent) {
		this.statisticEvent = RequestStoreJson.serialize(statisticEvent);
	}

}
