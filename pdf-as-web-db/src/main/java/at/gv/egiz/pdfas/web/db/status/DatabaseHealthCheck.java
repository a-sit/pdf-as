package at.gv.egiz.pdfas.web.db.status;

import lombok.NonNull;
import java.util.Collections;

import at.gv.egiz.pdfas.web.store.DBRequestStore;
import at.gv.egiz.status.Test;
import at.gv.egiz.status.TestResult;
import at.gv.egiz.status.TestStatus;
import at.gv.egiz.status.impl.BaseTestResult;

public class DatabaseHealthCheck implements Test {

	private final @NonNull DBRequestStore requestStore;
	
	public DatabaseHealthCheck(@NonNull DBRequestStore requestStore) {
		this.requestStore = requestStore;
	}
	
	@Override
	public @NonNull String getName() {
		return "DB";
	}

	@Override
	public long getCacheDelay() {
		return 300000;
	}

	@Override
	public @NonNull TestResult runTest() {
		try {
			this.requestStore.checkHealth();
			return new BaseTestResult(TestStatus.OK);
		} catch(Throwable e) {
			return new BaseTestResult(TestStatus.FAILED, Collections.singletonList(e.getMessage()));
		}
	}

}
