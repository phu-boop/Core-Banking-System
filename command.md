## command line update graphify
- graphify update .
## run service

## identity
./mvnw -f services/identity-service/pom.xml spring-boot:run \
  -Dspring-boot.run.profiles=local                                    

## account
./mvnw -f services/account-service/pom.xml spring-boot:run \
  -Dspring-boot.run.profiles=local


## reload for .env service
source ~/.zshrc
cbs-env account-service


## command seed database(account)
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar   --issuer http://localhost:8180/realms/core-banking   retail-seed prepare   --idempotency-key DEMO-CUST-001-local-01   --reason "Prepare local UI customer"   --ticket-reference LOCAL-SEED-1001