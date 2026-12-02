package com.promiseledger.assessment;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "company_assessment_inputs", uniqueConstraints = @UniqueConstraint(name = "uk_company_assessment_inputs",
		columnNames = { "company_assessment_id", "input_type", "input_id" }))
public class CompanyAssessmentInput {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "id", length = 36, nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "company_assessment_id", nullable = false, updatable = false)
	private CompanyAssessment assessment;

	@Column(name = "input_type", nullable = false, length = 40)
	private String inputType;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "input_id", length = 36, nullable = false, updatable = false)
	private UUID inputId;

	protected CompanyAssessmentInput() {
	}

	public CompanyAssessmentInput(CompanyAssessment assessment, String inputType, UUID inputId) {
		this.assessment = assessment;
		this.inputType = inputType;
		this.inputId = inputId;
	}

	public String getInputType() {
		return inputType;
	}

	public UUID getInputId() {
		return inputId;
	}

}
