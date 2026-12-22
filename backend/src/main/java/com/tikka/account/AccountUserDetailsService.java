package com.tikka.account;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
class AccountUserDetailsService implements UserDetailsService {

	private final AccountRepository accounts;

	AccountUserDetailsService(AccountRepository accounts) {
		this.accounts = accounts;
	}

	@Override
	public UserDetails loadUserByUsername(String email) {
		Account account = accounts.findByEmail(email).orElseThrow(() -> new UsernameNotFoundException(email));
		return org.springframework.security.core.userdetails.User.withUsername(account.getEmail())
				.password(account.getPasswordHash())
				.authorities(AuthorityUtils.createAuthorityList("ROLE_" + account.getRole()))
				.build();
	}

}
