package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

@Schema(oneOf = {ArtistBoatItem.SurveyBoat.class, ArtistBoatItem.ProjectBoat.class}, discriminatorProperty = "type")
public sealed interface ArtistBoatItem {
    record MyParticipation(Long participationId, Integer boardingNumber, Integer waitingNumber, ParticipationStatus status) {}
    record DisplayPriceTier(int minQuantity, PriceDisplay unitPrice) {}

    @Schema(name = "ArtistSurveyBoat")
    record SurveyBoat(@Schema(allowableValues = "SURVEY") String type, Long surveyId, String title,
                      String description, String thumbnailUrl, LocalDate deadline, long respondentCount,
                      long requestedQuantity, int estimatedUnitPrice, List<Survey.PriceTier> priceTiers,
                      Integer myResponseQuantity, PriceDisplay displayEstimatedUnitPrice,
                      List<DisplayPriceTier> displayPriceTiers) implements ArtistBoatItem {}

    @Schema(name = "ArtistProjectBoat")
    record ProjectBoat(@Schema(allowableValues = "PROJECT") String type, Long projectId, String title,
                       String thumbnailUrl, ProjectStatus status, LocalDate deadline, int unitPrice,
                       int goalQuantity, int currentQuantity, List<String> shipCountryCodes,
                       MyParticipation myParticipation, PriceDisplay displayUnitPrice,
                       long goalAmount, long fundedAmount, PriceDisplay displayGoalAmount,
                       PriceDisplay displayFundedAmount) implements ArtistBoatItem {}
}
