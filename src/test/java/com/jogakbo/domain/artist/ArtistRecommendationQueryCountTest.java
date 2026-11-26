package com.jogakbo.domain.artist;

import com.jogakbo.domain.artist.repository.ArtistRecommendationRepository;
import com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.History;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.util.*;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ArtistRecommendationQueryCountTest {
    @Test void anonymousRequestsNeverReadMemberTables() {
        var jdbc=mock(NamedParameterJdbcTemplate.class);
        assertThat(new ArtistRecommendationRepository(jdbc).context(null).taste()).isEmpty();
        verifyNoInteractions(jdbc);
    }

    @Test void sparseAndLargeHistoriesBothUseExactlyTwoQueries() {
        for(int size:List.of(1,1000)) {
            var jdbc=mock(NamedParameterJdbcTemplate.class);
            // Map through the actual RowMapper so the member-type gate is covered.
            when(jdbc.query(startsWith("select member_type"),anyMap(),any(RowMapper.class))).thenAnswer(call -> {
                var rs=mock(java.sql.ResultSet.class);
                when(rs.getString(1)).thenReturn("FAN");when(rs.getString(2)).thenReturn("JP");
                RowMapper<?> mapper=call.getArgument(2);return List.of(mapper.mapRow(rs,0));
            });
            when(jdbc.query(startsWith("select a.id"),anyMap(),any(RowMapper.class)))
                    .thenReturn(IntStream.range(0,size).mapToObj(i->new History(i,"CHARACTER",1)).toList());
            var repository=new ArtistRecommendationRepository(jdbc);
            assertThat(repository.context(17L).taste()).hasSize(5);
            verify(jdbc,times(2)).query(anyString(),anyMap(),any(RowMapper.class));
            verifyNoMoreInteractions(jdbc);
        }
    }
}
