API=http://localhost:8080/v1/auth
JSON="Content-Type: application/json"
MOBILE=9$(date +%s | tail -c 10)

USER_ID=$(curl -s -X POST $API/register -H "$JSON" \
  -d "{\"fullName\":\"Test User\",\"mobile\":\"$MOBILE\",\"password\":\"Test@12345\",\"confirmPassword\":\"Test@12345\"}" \
  | sed -n 's/.*"userId":"\([^"]*\)".*/\1/p')

echo "Registered $MOBILE"
read -p "Type the OTP from IntelliJ: " CODE

echo "--- verify"
curl -s -X POST $API/verify-otp -H "$JSON" -d "{\"userId\":\"$USER_ID\",\"code\":\"$CODE\"}"
echo; echo "--- login"
curl -s -c cookies.tmp -X POST $API/login -H "$JSON" -d "{\"mobile\":\"$MOBILE\",\"password\":\"Test@12345\"}"
echo; echo "--- me"
curl -s -b cookies.tmp $API/me
echo; rm -f cookies.tmp