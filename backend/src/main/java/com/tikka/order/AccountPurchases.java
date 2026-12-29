package com.tikka.order;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What other modules may ask about the purchases of an account, as PostgreSQL has them. */
@Component
public class AccountPurchases {

	private final JdbcClient jdbc;

	AccountPurchases(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Whether the account has tickets or a payment waiting for its answer. */
	public boolean any(long accountId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM orders WHERE account_id = ? AND status IN ('PAID', 'PENDING'))")
				.param(accountId).query(Boolean.class).single();
	}

}
