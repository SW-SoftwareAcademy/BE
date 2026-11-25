package com.jogakbo.domain.support.dto.request;
import com.jogakbo.domain.support.entity.SupportInquiry.Category;
import jakarta.validation.constraints.*;
public final class SupportInquiryRequests {
    private SupportInquiryRequests(){}
    public record Create(@NotNull Category category,@NotBlank @Size(max=100) String title,@NotBlank @Size(max=2000) String content,@Positive Long projectId){
        public Create{title=title==null?null:title.strip();content=content==null?null:content.strip();}
    }
    public record Answer(@NotBlank @Size(max=5000) String content,@NotNull @PositiveOrZero Long expectedVersion){
        public Answer{content=content==null?null:content.strip();}
    }
}
