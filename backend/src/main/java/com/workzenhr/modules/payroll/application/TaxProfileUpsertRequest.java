package com.workzenhr.modules.payroll.application;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.deser.std.StdDeserializer;

import java.io.IOException;
import java.math.BigDecimal;

public record TaxProfileUpsertRequest(String employeeId, String financialYear, String regime, BigDecimal rentPaidAnnual, Boolean metroCity, BigDecimal priorEmployerIncome, BigDecimal priorEmployerTds, BigDecimal otherIncome, BigDecimal housePropertyLoss,
        @JsonDeserialize(using = TaxProfileUpsertRequest.DeclarationsDeserializer.class) String declarations,
        Boolean isSeniorSelf, Boolean isVerySeniorSelf, BigDecimal specialRateIncomeAnnual) {

    /** Back-compat constructor (Wave AC): senior/special-rate inputs absent. */
    public TaxProfileUpsertRequest(String employeeId, String financialYear, String regime, BigDecimal rentPaidAnnual, Boolean metroCity, BigDecimal priorEmployerIncome, BigDecimal priorEmployerTds, BigDecimal otherIncome, BigDecimal housePropertyLoss, String declarations) {
        this(employeeId, financialYear, regime, rentPaidAnnual, metroCity, priorEmployerIncome, priorEmployerTds, otherIncome, housePropertyLoss, declarations, null, null, null);
    }

    /**
     * Accepts declarations as a JSON object ({@code {"80C": 75000}}) or a raw
     * JSON string. Objects are stored as compact JSON text, which is exactly
     * what the compute engine parses back into a Map.
     */
    static final class DeclarationsDeserializer extends StdDeserializer<String> {

        DeclarationsDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
            JsonToken token = parser.currentToken();
            if (token == JsonToken.VALUE_NULL) {
                return null;
            }
            if (token == JsonToken.VALUE_STRING) {
                return parser.getValueAsString();
            }
            if (token == JsonToken.START_OBJECT) {
                JsonNode node = parser.readValueAsTree();
                return node.toString();
            }
            throw context.weirdStringException("Tax declarations must be a JSON object or string.",
                    String.class, "");
        }
    }
}
