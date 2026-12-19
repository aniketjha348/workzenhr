package com.workzenhr.modules.documents.application;

import java.util.List;

/**
 * Category taxonomy (issue #116). One authoritative list shared by the upload
 * picker and the planned retention policy: a category carries its display
 * label, whether an expiry date is expected, and the retention window.
 *
 * <p>Retention is <b>not enforced</b> in this slice — no job deletes or
 * archives documents yet. The numbers are the contract the retention job will
 * use, exposed to the UI so HR sees what the policy will be.
 */
public final class DocumentTaxonomy {

    private static final List<DocumentCategoryDTO> CATEGORIES = List.of(
            new DocumentCategoryDTO("OFFER_LETTER", "Offer letter", 96, false,
                    "Offer, appointment and employment letters."),
            new DocumentCategoryDTO("CONTRACT", "Contract", 96, false,
                    "Signed contracts and agreements."),
            new DocumentCategoryDTO("CERTIFICATE", "Certificate", 60, false,
                    "Education, training and professional certificates."),
            new DocumentCategoryDTO("POLICY", "Policy", 60, false,
                    "Company policies and handbooks; set an expiry when the policy is reviewed annually."),
            new DocumentCategoryDTO("ID_PROOF", "ID proof", 36, true,
                    "Government identity and address proofs; the expiry date matters."),
            new DocumentCategoryDTO("OTHER", "Other", 24, false,
                    "Anything that does not fit another category."));

    private DocumentTaxonomy() {
    }

    public static List<DocumentCategoryDTO> categories() {
        return CATEGORIES;
    }

    public static boolean contains(String value) {
        return CATEGORIES.stream().anyMatch(category -> category.value().equals(value));
    }

    public static DocumentCategoryDTO find(String value) {
        return CATEGORIES.stream().filter(category -> category.value().equals(value)).findFirst().orElse(null);
    }
}
