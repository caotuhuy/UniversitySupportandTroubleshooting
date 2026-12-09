package com.donga.qlhotro.service;

import com.donga.qlhotro.dto.TechnicianScoreDTO;

import java.util.List;
import java.util.Optional;

public interface TechnicianScoringService {

    /**
     * Chấm điểm và xếp hạng các kỹ thuật viên cho một danh mục sự cố và chuyên môn yêu cầu.
     */
    List<TechnicianScoreDTO> scoreTechnicians(Long categoryId, String requiredSpecialty);

    /**
     * Chọn kỹ thuật viên phù hợp nhất đủ điều kiện tiếp nhận.
     */
    Optional<TechnicianScoreDTO> selectBestTechnician(Long categoryId, String requiredSpecialty);
}
