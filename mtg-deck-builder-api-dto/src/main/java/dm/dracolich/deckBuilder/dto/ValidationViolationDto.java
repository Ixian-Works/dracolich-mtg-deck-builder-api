package dm.dracolich.deckBuilder.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dm.dracolich.deckBuilder.dto.enums.ValidationSeverity;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidationViolationDto(
        String rule,
        String message,
        @JsonProperty("card_name") String cardName,
        ValidationSeverity severity,
        // Only on legality_unknown: which cards were not checked, and why.
        UncheckedCardsDto unchecked) {

    public ValidationViolationDto(String rule, String message, String cardName, ValidationSeverity severity) {
        this(rule, message, cardName, severity, null);
    }
}
