set -e
D=app/src/main/assets
mkdir -p $D
curl -fL https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip -o /tmp/model.zip
unzip -qo /tmp/model.zip -d /tmp/model
rm -rf $D/model-en-us; mv /tmp/model/vosk-model-small-en-us-0.15 $D/model-en-us
echo small-en-us-0.15 > $D/model-en-us/uuid
