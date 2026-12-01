package ec.rehabelite.clinicalrecords.domain.assessment;

import ec.rehabelite.clinicalrecords.domain.assessment.PlanCatalog.IcfItem;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores an ICF category by its code (b280), not by the name of the enum constant. */
@Converter
public class IcfItemConverter implements AttributeConverter<IcfItem, String> {

    @Override
    public String convertToDatabaseColumn(IcfItem item) {
        return item == null ? null : item.code();
    }

    @Override
    public IcfItem convertToEntityAttribute(String code) {
        return code == null ? null : IcfItem.fromCode(code);
    }

}
