package com.tikka.account;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** The logged-in account as other modules see it: its id travels in the session. */
public class AccountPrincipal extends User {

	private static final long serialVersionUID = 1L;

	private final long id;

	AccountPrincipal(long id, String email, String passwordHash, Collection<? extends GrantedAuthority> authorities) {
		super(email, passwordHash, authorities);
		this.id = id;
	}

	public long id() {
		return id;
	}

}
