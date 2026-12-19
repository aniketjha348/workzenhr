package com.workzenhr.modules.lifecycle.infrastructure;

import com.workzenhr.modules.lifecycle.domain.OfferLetter;
import com.workzenhr.modules.lifecycle.infrastructure.OfferLetterRepository;
import com.workzenhr.platform.tenant.OfferEsignPort;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Lifecycle-owned adapter for {@link OfferEsignPort} (issue #116): mirrors the
 * documents-owned e-sign envelope state onto {@code offer_letter.esign_*}
 * columns. The documents module never imports lifecycle; the port is the
 * boundary, wired at runtime by Spring.
 */
@Component
public class OfferEsignPortAdapter implements OfferEsignPort {

    private final OfferLetterRepository offerRepository;

    public OfferEsignPortAdapter(OfferLetterRepository offerRepository) {
        this.offerRepository = offerRepository;
    }

    @Override
    public Optional<OfferEsignState> find(String tenantId, String offerId) {
        if (tenantId == null || offerId == null) {
            return Optional.empty();
        }
        return offerRepository.findByIdAndTenantIdAndDeletedAtIsNull(offerId, tenantId)
                .map(offer -> new OfferEsignState(
                        offer.getEsignStatus(), offer.getEsignEnvelopeId(), offer.getEsignSignedDocumentId()));
    }

    @Override
    public void update(String tenantId, String offerId, String status, String envelopeId, String signedDocumentId) {
        if (tenantId == null || offerId == null) {
            return;
        }
        Optional<OfferLetter> found = offerRepository.findByIdAndTenantIdAndDeletedAtIsNull(offerId, tenantId);
        if (found.isEmpty()) {
            return;
        }
        OfferLetter offer = found.get();
        if (status != null && !status.isBlank()) {
            offer.setEsignStatus(status);
        }
        if (envelopeId != null) {
            offer.setEsignEnvelopeId(envelopeId);
        }
        if (signedDocumentId != null) {
            offer.setEsignSignedDocumentId(signedDocumentId);
        }
        offerRepository.save(offer);
    }
}
