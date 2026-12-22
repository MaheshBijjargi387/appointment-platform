API=http://localhost:8080/v1
JSON="Content-Type: application/json"

echo "--- login"
curl -s -c cookies.tmp -X POST $API/auth/login -H "$JSON" \
  -d '{"mobile":"9876543217","password":"Test@12345"}'

ID=$(curl -s $API/public/categories | sed -n 's/.*"id":"\([^"]*\)","name":"Healthcare".*/\1/p')

echo; echo "--- publish"
curl -s -w " (HTTP %{http_code})" -b cookies.tmp -X PUT $API/admin/categories/$ID/forms/REGISTRATION \
  -H "$JSON" -d @form.json

echo; echo "--- read"
curl -s -w " (HTTP %{http_code})" $API/public/categories/$ID/forms/REGISTRATION
echo; rm -f cookies.tmp