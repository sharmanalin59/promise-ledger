package com.promiseledger.secrets;

import java.util.Optional;

public interface SecretStore {

	boolean enabled();

	Optional<String> get(String secretId);

}
