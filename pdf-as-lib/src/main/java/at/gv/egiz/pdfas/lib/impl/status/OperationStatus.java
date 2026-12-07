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
package at.gv.egiz.pdfas.lib.impl.status;

import java.util.HashMap;
import java.util.Map;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.settings.ISettings;
import at.gv.egiz.pdfas.lib.api.sign.SignParameter;
import at.gv.egiz.pdfas.lib.backend.PDFASBackend;
import at.gv.egiz.pdfas.lib.impl.backend.BackendLoader;
import at.gv.egiz.pdfas.lib.impl.configuration.GlobalConfiguration;
import at.gv.egiz.pdfas.lib.impl.configuration.PlaceholderConfiguration;
import at.gv.egiz.pdfas.lib.impl.configuration.SignatureProfileConfiguration;
import lombok.Getter;
import lombok.NonNull;

public class OperationStatus {

    @Getter
    private final @NonNull SignParameter signParameter;

    @Getter
    private final @NonNull Map<String, String> metaInformations = new HashMap<String, String>();

    public OperationStatus(@NonNull SignParameter signParameter) {
        this.signParameter = signParameter;
    }

    public @NonNull PDFASBackend getBackend() throws PDFASError {
        return BackendLoader.getPDFASBackend(signParameter.getConfiguration());
    }

    public @NonNull PlaceholderConfiguration getPlaceholderConfiguration() {
        return new PlaceholderConfiguration(signParameter.getConfiguration());
    }

    public @NonNull GlobalConfiguration getGlobalConfiguration() {
        return new GlobalConfiguration(signParameter.getConfiguration());
    }

    public @NonNull SignatureProfileConfiguration getSignatureProfileConfiguration(@NonNull String profileID) {
        return new SignatureProfileConfiguration(this.signParameter.getConfiguration(), profileID);
    }

    public @NonNull ISettings getSettings() {
        return this.signParameter.getConfiguration();
    }

    public String getTransactionId() {
      return this.signParameter.getTransactionId();
    }
}
