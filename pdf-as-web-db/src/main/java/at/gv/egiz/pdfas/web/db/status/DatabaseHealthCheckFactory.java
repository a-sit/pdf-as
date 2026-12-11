package at.gv.egiz.pdfas.web.db.status;

import lombok.NonNull;
import lombok.SneakyThrows;
import java.util.List;

import at.gv.egiz.pdfas.web.store.DBRequestStore;
import at.gv.egiz.pdfas.web.store.RequestStore;
import at.gv.egiz.status.Test;
import at.gv.egiz.status.TestFactory;

public class DatabaseHealthCheckFactory implements TestFactory {

	@Override
	@SneakyThrows
	public @NonNull List<Test> createTests() {
		return RequestStore.getInstance() instanceof DBRequestStore store
				? List.of(new DatabaseHealthCheck(store)) : List.of();
	}

}
