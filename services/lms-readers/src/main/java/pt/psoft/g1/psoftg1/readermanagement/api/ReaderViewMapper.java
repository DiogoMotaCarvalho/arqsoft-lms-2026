package pt.psoft.g1.psoftg1.readermanagement.api;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.shared.api.MapperInterface;

@Mapper(componentModel = "spring")
public abstract class ReaderViewMapper extends MapperInterface {

    @Named(value = "toReaderView")
    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "email", source = "userId")
    @Mapping(target = "birthDate", source = "birthDate.birthDate")
    @Mapping(target = "phoneNumber", source = "phoneNumber")
    @Mapping(target = "gdprConsent", source = "gdprConsent")
    @Mapping(target = "readerNumber", source = "readerNumber")
    @Mapping(target = "photo", expression = "java(generatePhotoUrl(readerDetails))")
    @Mapping(target = "interestList", source = "interestGenreIds")
    @Mapping(target = "membershipStatus", source = "membershipStatus")
    public abstract ReaderView toReaderView(ReaderDetails readerDetails);

    @Mapping(target = ".", qualifiedByName = "toReaderView")
    public abstract List<ReaderView> toReaderView(Iterable<ReaderDetails> readerList);

    @Named(value = "toReaderQuoteView")
    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "email", source = "userId")
    @Mapping(target = "birthDate", source = "birthDate.birthDate")
    @Mapping(target = "phoneNumber", source = "phoneNumber")
    @Mapping(target = "gdprConsent", source = "gdprConsent")
    @Mapping(target = "readerNumber", source = "readerNumber")
    @Mapping(target = "photo", expression = "java(generatePhotoUrl(readerDetails))")
    @Mapping(target = "interestList", source = "interestGenreIds")
    @Mapping(target = "membershipStatus", source = "membershipStatus")
    @Mapping(target = "quote", ignore = true)
    public abstract ReaderQuoteView toReaderQuoteView(ReaderDetails readerDetails);

    protected String generatePhotoUrl(ReaderDetails readerDetails) {
        String[] readerNumberSplit = readerDetails.getReaderNumber().split("/");
        return ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/readers/{year}/{seq}/photo")
                .buildAndExpand(
                        Integer.parseInt(readerNumberSplit[0]),
                        Integer.parseInt(readerNumberSplit[1]))
                .toUri()
                .toString();
    }
}
