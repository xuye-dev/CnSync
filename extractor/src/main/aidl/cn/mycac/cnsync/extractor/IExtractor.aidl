// root 提取服务只开放固定动作，不接受命令或地址参数；结果为 ExtractionResult 的 JSON 文本。
package cn.mycac.cnsync.extractor;

interface IExtractor {
    String extractMembers();
    String extractLeague();
    String extractWar();
    String performStep(String step);
}
