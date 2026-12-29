package pt.psoft.g1.psoftg1.bookmanagement.api;

import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;

@Mapper(componentModel = "spring")
public interface BookCopyViewMapper {

    @Mapping(target = "status", expression = "java(copy.getStatus().name())")
    BookCopyView toBookCopyView(BookCopy copy);

    List<BookCopyView> toBookCopyView(List<BookCopy> copies);
}
