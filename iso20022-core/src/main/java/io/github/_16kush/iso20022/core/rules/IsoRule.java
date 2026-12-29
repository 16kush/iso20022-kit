package io.github._16kush.iso20022.core.rules;

import io.github._16kush.iso20022.core.model.CanonicalDocument;
import java.util.List;

public interface IsoRule {

    RuleMetadata metadata();

    List<Violation> evaluate(CanonicalDocument document);
}
