package com.promiseledger.reconciliation;

final class HashEmbeddingClient {

	private final int dimensions;

	HashEmbeddingClient(int dimensions) {
		this.dimensions = dimensions;
	}

	float[] embed(String text) {
		float[] values = new float[this.dimensions];
		for (String term : ObjectiveText.normalize(text).split(" ")) {
			if (term.isBlank()) {
				continue;
			}
			values[Math.floorMod(term.hashCode(), this.dimensions)] += 1f;
		}
		float norm = 0f;
		for (float value : values) {
			norm += value * value;
		}
		norm = (float) Math.sqrt(norm);
		if (norm == 0f) {
			return values;
		}
		for (int i = 0; i < values.length; i++) {
			values[i] /= norm;
		}
		return values;
	}

}
