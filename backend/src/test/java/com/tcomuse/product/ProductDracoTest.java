package com.tcomuse.product;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ProductDracoTest {
    // 정점 셋짜리 삼각형을 위치 18, UV 16, 법선 12비트로 인코딩했다. 실제 상품 파일은 저장하지 않는다.
    private static final byte[] TRIANGLE =
            Base64.getDecoder()
                    .decode(
                            "RFJBQ08CAgEBAAAAAwEDAQAAAQf/AREBAQABAQABAQAE/wAAAAAAAQAAAgAAAQAJAwAAAgEDCQIAAQIBAQkDAAIDAQQBBAADAQEBAQADA1UVrSoDBHCBMRAAAAAA//8DAAAAAAAAAAAAAAAAAAAAgD8SAQEBAAMDVRWtKgMEcIEZAgAAAAD//wAAAAAAAAAAAAAAAIA/EAADAQAMA60qI1UVA69agQD4PwD/DwAA/wcAAAwBAQEAAgMBQAEACQAAAAAAfwAAAA==");

    static byte[] sample() throws IOException {
        var mapper = new JsonMapper();
        ObjectNode gltf =
                (ObjectNode)
                        mapper.readTree(
                                """
                                {
                                  "asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
                                  "accessors":[
                                    {"componentType":5125,"count":3,"type":"SCALAR","min":[0],"max":[2]},
                                    {"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                                    {"componentType":5126,"count":3,"type":"VEC2","min":[0,0],"max":[1,1]},
                                    {"componentType":5126,"count":3,"type":"VEC3","min":[0,0,1],"max":[0,0,1]},
                                    {"componentType":5120,"normalized":true,"count":3,"type":"VEC4","min":[127,0,0,127],"max":[127,0,0,127]}],
                                  "images":[{"mimeType":"image/jpeg","bufferView":1},{"mimeType":"image/jpeg","bufferView":2},{"mimeType":"image/png","bufferView":3}],
                                  "textures":[{"source":0},{"source":1},{"source":2}],
                                  "materials":[{"pbrMetallicRoughness":{"baseColorFactor":[1,1,1,1],"baseColorTexture":{"index":0},"metallicFactor":1,"roughnessFactor":1,"metallicRoughnessTexture":{"index":1}},"normalTexture":{"index":2,"scale":1},"doubleSided":false}],
                                  "meshes":[{"primitives":[{"attributes":{"POSITION":1,"NORMAL":3,"TANGENT":4,"TEXCOORD_0":2},"indices":0,"material":0,"mode":4,
                                    "extensions":{"KHR_draco_mesh_compression":{"bufferView":0,"attributes":{"POSITION":0,"TEXCOORD_0":1,"NORMAL":2,"TANGENT":3}}}}]}],
                                  "extensionsRequired":["KHR_mesh_quantization","KHR_draco_mesh_compression"],
                                  "extensionsUsed":["KHR_mesh_quantization","KHR_draco_mesh_compression"]
                                }
                                """);
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        var jpg = new ByteArrayOutputStream();
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "JPEG", jpg);
        ImageIO.write(image, "PNG", png);
        var bin = new ByteArrayOutputStream();
        var views = gltf.putArray("bufferViews");
        for (var part :
                List.of(TRIANGLE, jpg.toByteArray(), jpg.toByteArray(), png.toByteArray())) {
            views.addObject()
                    .put("buffer", 0)
                    .put("byteOffset", bin.size())
                    .put("byteLength", part.length);
            bin.write(part);
            while (bin.size() % 4 != 0) bin.write(0);
        }
        gltf.putArray("buffers").addObject().put("byteLength", bin.size());
        byte[] header = mapper.writeValueAsBytes(gltf);
        int size = (header.length + 3) / 4 * 4;
        var glb = ByteBuffer.allocate(28 + size + bin.size()).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(0x46546c67)
                .putInt(2)
                .putInt(glb.capacity())
                .putInt(size)
                .putInt(0x4e4f534a)
                .put(header);
        while (glb.position() % 4 != 0) glb.put((byte) 32);
        return glb.putInt(bin.size()).putInt(0x004e4942).put(bin.toByteArray()).array();
    }

    @Test
    @DisplayName("T-319-11 사진과 함께 V11 형식만 받고, 손상된 메시와 텍스처를 거른다")
    void verify() throws Exception {
        byte[] model = sample();
        assertThat(ProductGlb.validUpload(model, 1)).isTrue();
        assertThat(ProductGlb.validUpload(model, 0)).isFalse();
        assertThat(ProductGlb.valid(model)).isFalse();
        assertThat(ProductGlb.validUpload(new byte[ProductGlb.MAX_DRACO_BYTES + 1], 1)).isFalse();
        int start = 28 + ByteBuffer.wrap(model).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
        for (int offset : new int[] {0, 12, 13, (TRIANGLE.length + 3) / 4 * 4}) {
            byte[] bad = model.clone();
            bad[start + offset] = 0;
            assertThat(ProductGlb.validUpload(bad, 1)).isFalse();
        }
    }
}
