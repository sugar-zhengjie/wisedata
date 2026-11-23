package com.wisedata.core.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.wisedata.core.entity.KnowledgeChunk;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface KnowledgeChunkMapper extends BaseMapper<KnowledgeChunk> {

    @Select("""
            SELECT * FROM knowledge_chunk
            WHERE project_id = #{projectId}
              AND MATCH(summary, content) AGAINST(#{query} IN NATURAL LANGUAGE MODE)
            LIMIT #{limit}
            """)
    List<KnowledgeChunk> bm25Search(@Param("projectId") Long projectId,
                                    @Param("query") String query,
                                    @Param("limit") int limit);
}