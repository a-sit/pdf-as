/*******************************************************************************
 * <copyright> Copyright 2014 by E-Government Innovation Center EGIZ, Graz, Austria </copyright>
 * PDF-AS has been contracted by the E-Government Innovation Center EGIZ, a
 * joint initiative of the Federal Chancellery Austria and Graz University of
 * Technology.
 * 
 * Licensed under the EUPL, Version 1.1 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 * http://www.osor.eu/eupl/
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 * 
 * This product combines work with different licenses. See the "NOTICE" text
 * file for details on the various modules and licenses.
 * The "NOTICE" text file is part of the distribution. Any derivative works
 * that you distribute must include a readable copy of the "NOTICE" text file.
 ******************************************************************************/
package at.gv.egiz.pdfas.web.store;

import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

import kotlin.Pair;
import lombok.val;
import org.apache.commons.collections4.map.PassiveExpiringMap;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.pdfas.web.session.JsonSessionRepository;

public class InMemoryRequestStore extends JsonSessionRepository implements IRequestStore {
  private record SessionEntry(byte[] json, long expires) { }
  private final Map<String, SessionEntry> sessions = new HashMap<>();

  // expires after 10 minutes
  private static final long DEFAULT_EXPIRATION = 10 * 60 * 1000;
  
  private Map<String, Pair<byte[], byte[]>> reqStore = new PassiveExpiringMap<>(DEFAULT_EXPIRATION);
  private Map<String, byte[]> respStore = new PassiveExpiringMap<>(DEFAULT_EXPIRATION);
  
  @Override
  protected synchronized byte[] load(String id) {
    SessionEntry entry = sessions.get(id);
    return entry == null ? null : entry.json();
  }

  @Override
  protected synchronized boolean store(String previousId, String id, byte[] json, long expires) {
    long now = System.currentTimeMillis();
    sessions.entrySet().removeIf(entry -> entry.getValue().expires() <= now);
    if (previousId != null && sessions.remove(previousId) == null) return false;
    sessions.put(id, new SessionEntry(json, expires));
    return true;
  }

  @Override
  public synchronized void deleteById(String id) {
    sessions.remove(id);
  }

	@Override
	public String createNewStoreEntry(PdfasSignRequest request, StatisticEvent event) {
		UUID id = UUID.randomUUID();
		String sid = id.toString();
		this.reqStore.put(sid, new Pair<>(RequestStoreJson.serialize(request), RequestStoreJson.serialize(event)));
		return sid;
	}

	@Override
	public Pair<PdfasSignRequest, StatisticEvent> fetchStoreEntry(String id) {
		if(reqStore.containsKey(id)) {
			val storeEntry = reqStore.get(id);
			val request = RequestStoreJson.deserialize(storeEntry.getFirst(), PdfasSignRequest.class);
			val event = RequestStoreJson.deserialize(storeEntry.getSecond(), StatisticEvent.class);
			reqStore.remove(id);
			return new Pair<>(request, event);
		}
		
		return null;
	}

  @Override
  public String createNewResponseEntry(PdfasSignResponse response) {
    String sid = UUID.randomUUID().toString();
    this.respStore.put(sid, RequestStoreJson.serialize(response));
    return sid;
    
  }

  @Override
  public PdfasSignResponse fetchStoreResponse(String id) {
    if (respStore.containsKey(id)) {
      PdfasSignResponse response = RequestStoreJson.deserialize(respStore.get(id), PdfasSignResponse.class);
      respStore.remove(id);
      return response;
      
    }
    
    return null;
  }

}
